package it.unipi.monstertamers.delegation;

import java.util.List;
import org.keycloak.Config;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProvider;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;

public final class GrantEntities implements JpaEntityProviderFactory {
    public JpaEntityProvider create(KeycloakSession session) {
        return new JpaEntityProvider() {
            public List<Class<?>> getEntities() { return List.of(Grant.class); }
            public String getChangelogLocation() { return "META-INF/mt-delegation-changelog.xml"; }
            public String getFactoryId() { return getId(); }
            public void close() { }
        };
    }
    public String getId() { return "mt-player-delegation"; }
    public void init(Config.Scope config) { }
    public void postInit(KeycloakSessionFactory factory) { }
    public void close() { }
}
