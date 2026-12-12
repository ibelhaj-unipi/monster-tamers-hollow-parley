package it.unipi.monstertamers.collectionservice.collection;

import java.sql.PreparedStatement;
import java.util.UUID;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class TeamPlayerWriteLock {
	private static final String LOCK_SQL = "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))";
	private final JdbcTemplate jdbc;

	public TeamPlayerWriteLock(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void lock(UUID playerId) {
		jdbc.execute((ConnectionCallback<Void>) connection -> {
			try (PreparedStatement statement = connection.prepareStatement(LOCK_SQL)) {
				statement.setString(1, playerId.toString());
				statement.execute();
			}
			return null;
		});
	}
}
