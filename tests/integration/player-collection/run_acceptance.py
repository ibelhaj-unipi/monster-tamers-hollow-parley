#!/usr/bin/env python3
"""Build exact Git objects and export only allowlisted acceptance evidence."""

import argparse
import hashlib
import json
import os
import platform
import re
import shutil
import subprocess
import tempfile
import uuid
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
SUITE = "it.unipi.monstertamers.playerservice.CollectionProviderContractTests"
REPORT_SUFFIX = "exact-provider"
REPORT_SUITE = f"{SUITE}({REPORT_SUFFIX})"
REPORT = f"/work/services/player-service/target/surefire-reports/TEST-{SUITE}-{REPORT_SUFFIX}.xml"
BUILD_FILES = (
    "Acceptance.Dockerfile",
    "run-in-container.sh",
    "fixtures/CollectionProviderContractTests.java",
    "fixtures/DurableCollectionFixture.java",
    "fixtures/PlayerCollectionIntegrationTests.java",
)
ISSUER_TEST = "collectionRejectsInvalidTokenIssuerLeaf"
ISSUER_VARIANTS = ("TRUSTED_REPLACEMENT", "EXPIRED", "UNTRUSTED")
ISSUER_XML_NAME = re.compile(
    rf"{ISSUER_TEST}\((?:{re.escape(SUITE)}[.$]|CollectionProviderContractTests[.$])?"
    r"InvalidIssuerLeaf\)\[([1-3])\]"
)
CASES = {
    "approvedCanonicalGrantReturnsVerifiableImmutableReceipt": ("receipt-replay", "Grant, replay, or recovery assertion failed."),
    "committedGrantSurvivesDatabaseRestart": ("persistence", "Database restart or saved state assertion failed."),
    "playerRejectsCollectionWithWrongConfiguredLeaf": ("player-tls", "Player pin rejection or recovery assertion failed."),
    "collectionRejectsTrustedReplacementPlayerLeaf": ("collection-source-tls", "Collection source pin rejection or no-write assertion failed."),
    f"{ISSUER_TEST}[TRUSTED_REPLACEMENT]": ("token-issuer-pin", "Trusted replacement issuer leaf or no-credential/no-write assertion failed."),
    f"{ISSUER_TEST}[EXPIRED]": ("token-issuer-expiry", "Expired issuer leaf or no-credential/no-write assertion failed."),
    f"{ISSUER_TEST}[UNTRUSTED]": ("token-issuer-trust", "Untrusted issuer leaf or recovery assertion failed."),
    "starterGrantRequiresAnAuthenticatedAndScopedService": ("authorization", "Caller, audience, scope or zero-write assertion failed."),
    "concurrentFirstGrantsCommitOneReceipt": ("concurrency", "Concurrent requests did not produce one durable receipt."),
    "insertFailureRollsBackReceiptAndOwnership": ("atomicity", "Ownership and receipt rollback or retry assertion failed."),
    "missingSourceIsForbiddenAndMismatchedSourceCannotAllocate": ("source-authorization", "Source status, binding or no-write assertion failed."),
    "authenticatedCatalogueIncludesTheThreeApprovedStarters": ("catalogue", "Authenticated starter catalogue assertion failed."),
    "ordinaryPlayerCannotCallLegacyInternalGrantRoute": ("legacy-authorization", "Legacy route denial or no-write assertion failed."),
}


class RunnerError(Exception):
    """Fixed diagnostic suitable for a public report."""


def checked(args, diagnostic, *, timeout=60, raw=False):
    # Keep process output away from public evidence and CI logs.
    try:
        result = subprocess.run(args, cwd=ROOT, env={**os.environ, "GIT_NO_REPLACE_OBJECTS": "1"},
                                stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                check=True, timeout=timeout)
    except (OSError, subprocess.SubprocessError) as error:
        raise RunnerError(diagnostic) from error
    if raw:
        return result.stdout
    return result.stdout.decode("utf-8", errors="replace").strip()


def resolve_commit(value):
    if value is None or not HEX40.fullmatch(value):
        raise RunnerError("Revision must be a full lowercase Git commit SHA.")
    resolved = checked(["git", "rev-parse", "--verify", f"{value}^{{commit}}"], "Commit is unavailable locally.")
    if resolved != value:
        raise RunnerError("Resolved object does not match the requested commit.")
    return resolved


def archive_service(service, revision, output):
    path = f"services/{service}-service"
    checked(["git", "cat-file", "-e", f"{revision}:{path}/pom.xml"], f"Selected {service} revision has no service module.")
    checked(["git", "archive", "--format=tar", f"--output={output}", revision, path],
            f"Could not export the selected {service} revision.")
    with output.open("rb") as stream:
        digest = hashlib.sha256()
        for chunk in iter(lambda: stream.read(65536), b""):
            digest.update(chunk)
        return digest.hexdigest()


def runner_file(revision, filename):
    path = HERE.relative_to(ROOT) / filename
    return checked(["git", "show", f"{revision}:{path.as_posix()}"],
                   "A required runner file is unavailable at the runner commit.", raw=True)


def stage_runner(revision, directory):
    for filename in BUILD_FILES:
        destination = directory / filename
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_bytes(runner_file(revision, filename))


def status_diagnostic(name, failure):
    category, description = CASES[name]
    # XML messages and captured streams stay private. Recognize only known HTTP codes.
    message = failure.get("message", "")
    match = re.search(r"expected: (403|503)\s+but was: (201|404)\b", message)
    if match:
        description += f" Expected HTTP {match.group(1)}, observed HTTP {match.group(2)}."
    return category, description


def parse_cases(raw):
    if len(raw) > 16 * 1024 * 1024 or b"<!DOCTYPE" in raw.upper():
        raise RunnerError("Acceptance XML exceeds the limit or contains a document type.")
    try:
        root = ET.fromstring(raw)
    except ET.ParseError as error:
        raise RunnerError("Acceptance XML is malformed.") from error
    if root.tag != "testsuite" or root.get("name") != REPORT_SUITE:
        raise RunnerError("Acceptance XML suite does not match the required gate.")
    seen = {}
    for node in root.findall("testcase"):
        name = node.get("name", "")
        issuer = ISSUER_XML_NAME.fullmatch(name)
        if issuer:
            name = f"{ISSUER_TEST}[{ISSUER_VARIANTS[int(issuer.group(1)) - 1]}]"
        if node.get("classname") not in (SUITE, REPORT_SUITE) or name not in CASES or name in seen:
            raise RunnerError("Acceptance XML contains unexpected or duplicate test cases.")
        failure = node.find("failure")
        error = node.find("error")
        if error is not None:
            seen[name] = {"status": "failed", "category": "execution", "diagnostic": "Test raised an execution error."}
        elif failure is not None:
            category, diagnostic = status_diagnostic(name, failure)
            seen[name] = {"status": "failed", "category": category, "diagnostic": diagnostic}
        elif node.find("skipped") is not None:
            seen[name] = {"status": "skipped", "category": "skipped", "diagnostic": "Required gate case was skipped."}
        else:
            seen[name] = {"status": "passed"}
    return [{"name": name, **seen.get(name, {"status": "not_run"})} for name in CASES]


def counts(cases):
    return {"total": len(cases), **{status: sum(case["status"] == status for case in cases)
            for status in ("passed", "failed", "skipped", "not_run")}}


def gate_exit(cases, container_exit):
    totals = counts(cases)
    if totals["not_run"] or totals["skipped"]:
        return 2
    if totals["failed"]:
        # Surefire signals test failures with a Maven exit status of 1.
        return 1 if container_exit == 1 else 2
    return 0 if container_exit == 0 else 2


def copy_evidence(container, path, temporary, limit):
    local = temporary / "sandbox-output"
    local.unlink(missing_ok=True)
    checked(["docker", "cp", f"{container}:{path}", str(local)], "Expected container evidence was unavailable.")
    if local.is_symlink() or not local.is_file() or local.stat().st_size > limit:
        raise RunnerError("Container evidence is not a regular file of the expected size.")
    return local.read_bytes()


def digest_evidence(container, path, temporary):
    raw = copy_evidence(container, path, temporary, 1024)
    match = re.match(rb"([0-9a-f]{64}) ", raw)
    if not match:
        raise RunnerError("Artifact digest is missing or invalid.")
    return match.group(1).decode("ascii")


def version_evidence(container, path, temporary, expression):
    raw = copy_evidence(container, path, temporary, 4096)
    match = re.fullmatch(expression, raw.splitlines()[0] if raw else b"")
    if not match:
        raise RunnerError("Runtime version evidence is invalid.")
    return match.group(1).decode("ascii")


def build_and_run(report, temporary):
    revisions = report["revisions"]
    for role in ("player", "collection"):
        revisions[role]["source_archive_sha256"] = archive_service(
            role, revisions[role]["commit"], temporary / f"{role}.tar")
    stage_runner(report["runner_commit"], temporary)
    labels = {
        f"org.monstertamers.{role}.{key}": revisions[role][field]
        for role in revisions
        for key, field in (("sha", "commit"), ("source-sha256", "source_archive_sha256"))
    }
    build_args = [
        value for role in revisions
        for value in ("--build-arg", f"{role.upper()}_SHA={revisions[role]['commit']}",
                      "--build-arg", f"{role.upper()}_SOURCE_SHA256={revisions[role]['source_archive_sha256']}")
    ]
    image = f"monster-tamers-acceptance:{uuid.uuid4().hex}"
    container = None
    try:
        checked(["docker", "build", "--quiet", "-f", str(temporary / "Acceptance.Dockerfile"),
                 "-t", image, *build_args, str(temporary)], "Isolated source build failed.", timeout=900)
        image_id = checked(["docker", "image", "inspect", "--format", "{{.Id}}", image], "Could not read the built image content ID.")
        if not image_id.startswith("sha256:") or not HEX64.fullmatch(image_id[7:]):
            raise RunnerError("Built image has an invalid content ID.")
        actual = json.loads(checked(["docker", "image", "inspect", "--format", "{{json .Config.Labels}}", image_id],
                                    "Could not inspect the built image provenance."))
        if not isinstance(actual, dict) or any(actual.get(key) != value for key, value in labels.items()):
            raise RunnerError("Built image provenance does not match the selected source commits.")
        report["environment"]["image_id"] = image_id
        image_platform = checked(
            ["docker", "image", "inspect", "--format", "{{.Os}}/{{.Architecture}}", image_id],
            "Could not inspect the built image platform.")
        if not re.fullmatch(r"linux/(amd64|arm64)", image_platform):
            raise RunnerError("Built image platform is unsupported.")
        report["environment"]["image_platform"] = image_platform
        container = checked(["docker", "create", "--network", "none", "--cap-drop", "ALL",
                             "--security-opt", "no-new-privileges", image_id],
                            "Could not create the isolated acceptance container.")
        checked(["docker", "start", container], "Could not start the isolated acceptance container.")
        result = checked(["docker", "wait", container], "Acceptance execution did not complete.", timeout=900)
        if not result.isdecimal() or int(result) > 255:
            raise RunnerError("Invalid container exit status.")
        report["container_exit_status"] = int(result)
        revisions["player"]["compiled_classes_sha256"] = digest_evidence(container, "/work/player-classes.sha256", temporary)
        revisions["collection"]["boot_jar_sha256"] = digest_evidence(container, "/work/collection-jar.sha256", temporary)
        report["cases"] = parse_cases(copy_evidence(container, REPORT, temporary, 16 * 1024 * 1024))
        report["environment"]["java"] = version_evidence(
            container, "/work/java-version.txt", temporary, rb'(?:openjdk|java) version "([0-9.]+)"(?: [0-9-]+)?(?: LTS)?')
        report["environment"]["postgresql"] = version_evidence(
            container, "/work/postgres-version.txt", temporary, rb"postgres \(PostgreSQL\) ([0-9.]+)")
        report["exit_status"] = gate_exit(report["cases"], report["container_exit_status"])
        if report["exit_status"] == 2:
            report["failure"] = "Acceptance did not complete with all required cases executed."
    finally:
        if container:
            cleanup(["docker", "rm", "-fv", container])
        cleanup(["docker", "image", "rm", image])


def cleanup(command):
    try:
        subprocess.run(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=30)
    except (OSError, subprocess.TimeoutExpired):
        pass


def write_reports(output, report):
    report["counts"] = counts(report["cases"])
    (output / "results.json").write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    lines = [
        "# Collection starter acceptance", "",
        f"- Started (UTC): {report['started_at']}",
        f"- Runner commit: `{report['runner_commit']}`",
        f"- Exit status: {report['exit_status']}", "",
        "| Service | Revision | Source archive SHA-256 | Tested artifact SHA-256 |",
        "| --- | --- | --- | --- |",
    ]
    for role, revision in report["revisions"].items():
        artifact = revision.get("compiled_classes_sha256", revision.get("boot_jar_sha256", "unavailable"))
        lines.append(f"| {role} | `{revision.get('commit', 'unavailable')}` | "
                     f"`{revision.get('source_archive_sha256', 'unavailable')}` | `{artifact}` |")
    lines.extend(["", "Environment", ""])
    lines.extend(f"- {key}: `{value}`" for key, value in report["environment"].items())
    lines.extend(["", ", ".join(f"{key} {value}" for key, value in report["counts"].items()), ""])
    if "failure" in report:
        lines.extend([report["failure"], ""])
    lines.extend(["| Test | Result | Category | Diagnostic |", "| --- | --- | --- | --- |"])
    for case in report["cases"]:
        lines.append(f"| `{case['name']}` | {case['status']} | {case.get('category', '')} | {case.get('diagnostic', '')} |")
    (output / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--player-sha", help="Required full Player commit SHA")
    parser.add_argument("--collection-sha", help="Required full Collection commit SHA")
    parser.add_argument("--output-dir", type=Path, help="New evidence directory (default: temporary directory)")
    args = parser.parse_args(argv)
    if args.output_dir:
        output = args.output_dir
        try:
            output.mkdir(mode=0o700, parents=True)
        except OSError:
            parser.error("--output-dir must be a new writable directory")
    else:
        output = Path(tempfile.mkdtemp(prefix="collection-acceptance-evidence-"))

    report = {
        "schema_version": 1,
        "started_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "runner_commit": "unavailable",
        "revisions": {"player": {}, "collection": {}},
        "environment": {"host_os": platform.system(), "host_arch": platform.machine(),
                        "backend": "Docker with no runtime network and disposable loopback PostgreSQL"},
        "cases": [{"name": name, "status": "not_run"} for name in CASES],
        "exit_status": 2,
    }
    try:
        report["revisions"]["player"]["commit"] = resolve_commit(args.player_sha)
        report["revisions"]["collection"]["commit"] = resolve_commit(args.collection_sha)
        revision = resolve_commit(checked(["git", "rev-parse", "HEAD"], "Runner commit is unavailable."))
        if runner_file(revision, "run_acceptance.py") != Path(__file__).read_bytes():
            raise RunnerError("Runner script differs from the reported commit.")
        report["runner_commit"] = revision
        if shutil.which("docker") is None:
            raise RunnerError("Docker is required for isolated builds and test execution.")
        docker_version = checked(["docker", "info", "--format", "{{.ServerVersion}}"], "Docker daemon is not available.")
        version = re.fullmatch(r"([0-9]+\.[0-9]+\.[0-9]+)(?:[-+][a-zA-Z0-9._-]+)?", docker_version)
        if not version:
            raise RunnerError("Docker server version is invalid.")
        report["environment"]["docker"] = version.group(1)
        with tempfile.TemporaryDirectory(prefix="collection-acceptance-sandbox-") as directory:
            build_and_run(report, Path(directory))
    except RunnerError as error:
        report["failure"] = str(error)
    except (OSError, ValueError):
        report["failure"] = "Runner could not read or write required infrastructure evidence."
    write_reports(output, report)
    print(f"Sanitized evidence: {output}")
    return report["exit_status"]


if __name__ == "__main__":
    raise SystemExit(main())
