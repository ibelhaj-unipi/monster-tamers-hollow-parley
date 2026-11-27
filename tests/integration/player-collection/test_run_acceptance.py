import hashlib
import json
import subprocess
import tarfile
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from xml.etree import ElementTree as ET

import run_acceptance as runner


def surefire_report(statuses=None, omitted=()):
    statuses = statuses or {}
    suite = ET.Element("testsuite", name=runner.REPORT_SUITE)
    for name in runner.CASES:
        if name in omitted:
            continue
        xml_name = name
        if name.startswith(runner.ISSUER_TEST):
            variant = name.split("[")[1].rstrip("]")
            index = runner.ISSUER_VARIANTS.index(variant) + 1
            xml_name = f"{runner.ISSUER_TEST}({runner.SUITE}$InvalidIssuerLeaf)[{index}]"
        case = ET.SubElement(suite, "testcase", name=xml_name, classname=runner.REPORT_SUITE)
        if name in statuses:
            result = ET.SubElement(case, statuses[name],
                                   message="expected: 403 but was: 404 Bearer secret-token")
            result.text = "-----BEGIN PRIVATE KEY----- secret-key"
        ET.SubElement(case, "system-out").text = "secret-from-environment"
    return ET.tostring(suite)


class AcceptanceRunnerTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.directory = Path(directory.name)
        self.head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=runner.ROOT, text=True).strip()

    def test_resolves_full_commit_and_rejects_non_commit_objects(self):
        self.assertEqual(runner.resolve_commit(self.head), self.head)
        tree = subprocess.check_output(
            ["git", "rev-parse", "HEAD^{tree}"], cwd=runner.ROOT, text=True).strip()
        for value in (None, "", "HEAD", self.head[:12], "0" * 40, tree):
            with self.subTest(value=value), self.assertRaises(runner.RunnerError):
                runner.resolve_commit(value)

    def test_missing_or_invalid_input_reports_without_building(self):
        for index, args in enumerate(([], ["--player-sha", self.head],
                                      ["--player-sha", "main", "--collection-sha", self.head])):
            output = self.directory / str(index)
            with self.subTest(args=args), patch.object(runner, "build_and_run") as build:
                self.assertEqual(runner.main([*args, "--output-dir", str(output)]), 2)
                build.assert_not_called()
                report = json.loads((output / "results.json").read_text())
                self.assertEqual(report["counts"]["not_run"], 13)
                self.assertEqual(report["exit_status"], 2)

    def test_archives_are_repeatable_and_contain_selected_git_objects(self):
        for service in ("player", "collection"):
            with self.subTest(service=service):
                path = f"services/{service}-service/pom.xml"
                first = self.directory / f"{service}.tar"
                second = self.directory / f"{service}-repeat.tar"
                expected = subprocess.check_output(["git", "show", f"{self.head}:{path}"], cwd=runner.ROOT)
                digest = runner.archive_service(service, self.head, first)
                self.assertEqual(digest, hashlib.sha256(first.read_bytes()).hexdigest())
                self.assertEqual(runner.archive_service(service, self.head, second), digest)
                with tarfile.open(first) as exported:
                    self.assertEqual(exported.pax_headers["comment"], self.head)
                    self.assertEqual(exported.extractfile(path).read(), expected)

    def test_rejects_image_with_different_revision_before_starting(self):
        report = {"revisions": {"player": {"commit": "a" * 40}, "collection": {"commit": "b" * 40}}}
        with patch.object(runner, "archive_service", return_value="c" * 64) as archive, \
                patch.object(runner, "stage_runner"), patch.object(runner, "cleanup"), \
                patch.object(runner, "checked", side_effect=["", "sha256:" + "d" * 64, "{}"]) as command:
            report["runner_commit"] = "e" * 40
            with self.assertRaisesRegex(runner.RunnerError, "provenance"):
                runner.build_and_run(report, self.directory)
        self.assertEqual([call.args[:2] for call in archive.call_args_list],
                         [("player", "a" * 40), ("collection", "b" * 40)])
        build = command.call_args_list[0].args[0]
        self.assertIn("PLAYER_SHA=" + "a" * 40, build)
        self.assertIn("COLLECTION_SHA=" + "b" * 40, build)
        self.assertIn("COLLECTION_SOURCE_SHA256=" + "c" * 64, build)
        self.assertEqual(command.call_count, 3)

    def test_reports_all_results_and_fails_on_missing_or_skipped_cases(self):
        failure = f"{runner.ISSUER_TEST}[EXPIRED]"
        error = "approvedCanonicalGrantReturnsVerifiableImmutableReceipt"
        skipped = "committedGrantSurvivesDatabaseRestart"
        omitted = "concurrentFirstGrantsCommitOneReceipt"
        cases = runner.parse_cases(surefire_report(
            {failure: "failure", error: "error", skipped: "skipped"}, omitted=(omitted,)))
        self.assertEqual({case["name"] for case in cases}, set(runner.CASES))
        self.assertEqual(runner.counts(cases),
                         {"total": 13, "passed": 9, "failed": 2, "skipped": 1, "not_run": 1})
        by_name = {case["name"]: case for case in cases}
        self.assertEqual(by_name[failure]["category"], "token-issuer-expiry")
        self.assertEqual(by_name[error]["category"], "execution")
        self.assertEqual(runner.gate_exit(cases, 1), 2)
        self.assertEqual(runner.gate_exit(runner.parse_cases(surefire_report()), 0), 0)
        self.assertEqual(runner.gate_exit(runner.parse_cases(surefire_report()), 137), 2)

    def test_suffixed_suite_accepts_unsuffixed_surefire_test_classes(self):
        suite = ET.fromstring(surefire_report())
        for case in suite.findall("testcase"):
            case.set("classname", runner.SUITE)
            case.set("name", case.get("name").replace(runner.SUITE + "$", ""))
        self.assertEqual(runner.counts(runner.parse_cases(ET.tostring(suite)))["passed"], 13)

    def test_failed_acceptance_exits_nonzero_and_writes_only_sanitized_evidence(self):
        failure = "missingSourceIsForbiddenAndMismatchedSourceCannotAllocate"

        def sandbox(report, temporary):
            report["cases"] = runner.parse_cases(surefire_report({failure: "failure"}))
            report["exit_status"] = runner.gate_exit(report["cases"], 1)

        checked = runner.checked
        with patch.object(runner, "runner_file", return_value=Path(runner.__file__).read_bytes()), \
                patch.object(runner.shutil, "which", return_value="docker"), \
                patch.object(runner, "build_and_run", side_effect=sandbox), \
                patch.object(runner, "checked", wraps=runner.checked) as command:
            def run(command_args, *args, **kwargs):
                if command_args[:2] == ["docker", "info"]:
                    return "28.0.1"
                return checked(command_args, *args, **kwargs)

            command.side_effect = run
            exit_status = runner.main(["--player-sha", self.head, "--collection-sha", self.head,
                                       "--output-dir", str(self.directory / "report")])
        self.assertEqual(exit_status, 1)
        for file in sorted((self.directory / "report").iterdir()):
            evidence = file.read_text()
            self.assertIn("Expected HTTP 403, observed HTTP 404.", evidence)
            self.assertIn("source-authorization", evidence)
            for secret in ("secret-token", "secret-key", "secret-from-environment", "BEGIN PRIVATE KEY"):
                self.assertNotIn(secret, evidence)

    def test_rejects_duplicate_case_and_xml_document_type(self):
        suite = ET.fromstring(surefire_report())
        suite.append(suite[0])
        for raw in (ET.tostring(suite), b"<!DOCTYPE testsuite><testsuite/>", b"<unclosed"):
            with self.subTest(raw=raw[:40]), self.assertRaises(runner.RunnerError):
                runner.parse_cases(raw)


if __name__ == "__main__":
    unittest.main()
