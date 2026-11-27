package bio.overture.keycloak.services;

import java.util.Collection;
import java.util.HashMap;
import org.keycloak.authorization.attribute.Attributes;
import org.keycloak.authorization.identity.Identity;
import org.keycloak.models.ClientModel;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;

/**
 * An authorization identity for a realm user, owned by this plugin so that one JAR works across
 * Keycloak versions. Keycloak moved its own UserModelIdentity to another package and module in
 * 26.2.0.
 */
public class UserIdentity implements Identity {

  private final RealmModel realm;
  private final UserModel user;

  /**
   * @param realm the realm the user belongs to
   * @param user the user this identity represents
   */
  public UserIdentity(RealmModel realm, UserModel user) {
    this.realm = realm;
    this.user = user;
  }

  @Override
  public String getId() {
    return user.getId();
  }

  @Override
  public Attributes getAttributes() {
    return Attributes.from(new HashMap<String, Collection<String>>(user.getAttributes()));
  }

  @Override
  public boolean hasRealmRole(String roleName) {
    RoleModel role = realm.getRole(roleName);
    return role != null && user.hasRole(role);
  }

  @Override
  public boolean hasClientRole(String clientId, String roleName) {
    ClientModel client = realm.getClientByClientId(clientId);
    if (client == null) {
      return false;
    }
    RoleModel role = client.getRole(roleName);
    return role != null && user.hasRole(role);
  }
}
