package it.unipi.monstertamers.collectionservice.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamMemberRepository extends JpaRepository<TeamMember, TeamMemberKey> {
	java.util.List<TeamMember> findAllByTeam_IdOrderByPositionAsc(java.util.UUID teamId);

	void deleteAllByTeam_Id(java.util.UUID teamId);
}
