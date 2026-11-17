package it.unipi.monstertamers.collectionservice.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Basic;

@Entity
@Table(name = "team_member", schema = "collection_service")
@IdClass(TeamMemberKey.class)
public class TeamMember {

	@Id
	@ManyToOne(optional = false, fetch = FetchType.LAZY)
	@JoinColumn(name = "team_id", nullable = false)
	private Team team;

	@Id
	@ManyToOne(optional = false, fetch = FetchType.LAZY)
	@JoinColumn(name = "owned_monster_id", nullable = false)
	private OwnedMonster ownedMonster;

	@Basic(optional = false)
	@Column(name = "player_id", nullable = false, updatable = false)
	private java.util.UUID playerId;

	@Column(nullable = false)
	private int position;

	protected TeamMember() {
	}

	public TeamMember(Team team, OwnedMonster ownedMonster, int position) {
		this.team = team;
		this.ownedMonster = ownedMonster;
		this.playerId = team.getPlayerId();
		this.position = position;
	}

	public Team getTeam() {
		return team;
	}

	public OwnedMonster getOwnedMonster() {
		return ownedMonster;
	}

	public int getPosition() {
		return position;
	}

}
