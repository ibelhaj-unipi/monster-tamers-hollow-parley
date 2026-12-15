package it.unipi.monstertamers.encounterservice.delegation;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.Binding;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.Grant;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.State;

public final class JdbcDelegationStore implements DelegatedCredentials.Store {

	private final JdbcTemplate jdbc;

	public JdbcDelegationStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean eligible(UUID encounterId, UUID playerId, boolean admission) {
		String sql = admission
				? "SELECT EXISTS (SELECT 1 FROM encounter_service.encounter_operations WHERE encounter_id=? AND player_id=? AND status='RESOLVING')"
				: "SELECT EXISTS (SELECT 1 FROM encounter_service.encounters WHERE encounter_id=? AND player_id=? AND effects_status='PENDING')";
		return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, encounterId, playerId));
	}

	@Override
	public Optional<Binding> find(UUID encounterId) {
		return jdbc.query("SELECT * FROM encounter_service.experimental_delegation_links WHERE encounter_id=?",
				(rs, index) -> new Binding(new Grant(rs.getObject("grant_id", UUID.class),
						rs.getObject("encounter_id", UUID.class), rs.getObject("player_id", UUID.class),
						rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("expires_at").toInstant(),
						State.valueOf(rs.getString("auth_state"))), rs.getString("issuer"), rs.getString("client_id")),
				encounterId).stream().findFirst();
	}

	@Override
	public Binding insert(Binding binding) {
		Grant grant = binding.grant();
		jdbc.update("""
				INSERT INTO encounter_service.experimental_delegation_links
				(encounter_id, player_id, grant_id, issuer, client_id, created_at, expires_at, auth_state)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (encounter_id) DO NOTHING
				""", grant.encounterId(), grant.playerId(), grant.grantId(), binding.issuer(), binding.clientId(),
				Timestamp.from(grant.createdAt()), Timestamp.from(grant.expiresAt()), grant.state().name());
		return find(grant.encounterId()).orElseThrow();
	}

	@Override
	public void authorizationRequired(UUID encounterId) {
		jdbc.update("UPDATE encounter_service.experimental_delegation_links SET auth_state='AUTHORIZATION_REQUIRED' WHERE encounter_id=? AND auth_state IN ('ACTIVE', 'EXPIRED')", encounterId);
	}

	@Override
	public boolean reconciled(UUID encounterId, UUID playerId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM encounter_service.encounters WHERE encounter_id=? AND player_id=? AND effects_status='RECONCILED')",
				Boolean.class, encounterId, playerId));
	}

	@Override
	public void closed(UUID encounterId) {
		jdbc.update("UPDATE encounter_service.experimental_delegation_links SET auth_state='CLOSED' WHERE encounter_id=?", encounterId);
	}
}
