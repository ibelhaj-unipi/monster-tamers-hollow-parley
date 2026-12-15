package it.unipi.monstertamers.delegation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "MT_DELEGATION", uniqueConstraints = @UniqueConstraint(columnNames = {"REALM_ID", "CLIENT_ID", "RESERVATION_ID"}))
public class Grant {
    @Id @Column(name = "ID", length = 36) String id;
    @Column(name = "REALM_ID", nullable = false, length = 255) String realmId;
    @Column(name = "CLIENT_ID", nullable = false, length = 255) String clientId;
    @Column(name = "SERVICE_SUBJECT", nullable = false, length = 255) String serviceSubject;
    @Column(name = "RESERVATION_ID", nullable = false, length = 36) String reservationId;
    @Column(name = "PLAYER_ID", nullable = false, length = 36) String playerId;
    @Column(name = "ISSUER", nullable = false, length = 2048) String issuer;
    @Column(name = "USER_SUBJECT", nullable = false, length = 255) String userSubject;
    @Column(name = "CREATED_AT", nullable = false) long createdAt;
    @Column(name = "EXPIRES_AT", nullable = false) long expiresAt;
    @Column(name = "STATUS", nullable = false, length = 16) String status;
    protected Grant() { }
}
