package it.unipi.monstertamers.delegation;

import org.keycloak.Config;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.services.resource.RealmResourceProvider;
import org.keycloak.services.resource.RealmResourceProviderFactory;

public final class DelegationFactory implements RealmResourceProviderFactory {
    private Settings settings;
    public void init(Config.Scope ignored) { settings = Settings.load(System.getenv()); }
    public String getId() { return "encounter-delegations"; }
    public RealmResourceProvider create(KeycloakSession session) {
        return new RealmResourceProvider() {
            public Object getResource() { return new Delegations(session, settings); }
            public void close() { }
        };
    }
    public void postInit(KeycloakSessionFactory factory) { }
    public void close() { if (settings != null && settings.http() != null) settings.http().close(); }
}
