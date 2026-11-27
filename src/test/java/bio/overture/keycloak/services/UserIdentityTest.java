package bio.overture.keycloak.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.keycloak.authorization.attribute.Attributes;
import org.keycloak.models.ClientModel;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class UserIdentityTest {

  private static final String USER_ID = "7c1e4b92-user-identity";
  private static final String CLIENT_ID = "apikeys-client";
  private static final String UNKNOWN_CLIENT_ID = "unknown-client";
  private static final String REALM_ROLE_NAME = "curator";
  private static final String MISSING_REALM_ROLE_NAME = "missing-realm-role";
  private static final String SUBMITTER_ROLE_NAME = "submitter";
  private static final String REVIEWER_ROLE_NAME = "reviewer";
  private static final String UNHELD_CLIENT_ROLE_NAME = "auditor";

  @Mock private RealmModel realm;
  @Mock private UserModel user;
  @Mock private ClientModel client;
  @Mock private RoleModel curatorRealmRole;
  @Mock private RoleModel heldRealmRole;
  @Mock private RoleModel submitterClientRole;
  @Mock private RoleModel reviewerClientRole;
  @Mock private RoleModel auditorClientRole;

  @Test
  @DisplayName("returns the id of the user")
  public void getIdReturnsUserId() {
    when(user.getId()).thenReturn(USER_ID);
    UserIdentity identity = new UserIdentity(realm, user);

    String identityId = identity.getId();

    assertEquals(USER_ID, identityId);
  }

  @Test
  @DisplayName("returns every value of a multi-valued attribute in order")
  public void getAttributesReturnsEveryValueOfMultiValuedAttributeInOrder() {
    Map<String, List<String>> userAttributes = new LinkedHashMap<>();
    userAttributes.put("institution", List.of("OICR", "Overture"));
    userAttributes.put("department", List.of("genomics"));
    when(user.getAttributes()).thenReturn(userAttributes);
    UserIdentity identity = new UserIdentity(realm, user);

    Attributes attributes = identity.getAttributes();

    assertTrue(attributes.exists("institution"));
    assertEquals(2, attributes.getValue("institution").size());
    assertEquals("OICR", attributes.getValue("institution").asString(0));
    assertEquals("Overture", attributes.getValue("institution").asString(1));
  }

  @Test
  @DisplayName("returns the single value of a single-valued attribute")
  public void getAttributesReturnsSingleValueOfSingleValuedAttribute() {
    Map<String, List<String>> userAttributes = new LinkedHashMap<>();
    userAttributes.put("institution", List.of("OICR", "Overture"));
    userAttributes.put("department", List.of("genomics"));
    when(user.getAttributes()).thenReturn(userAttributes);
    UserIdentity identity = new UserIdentity(realm, user);

    Attributes attributes = identity.getAttributes();

    assertTrue(attributes.exists("department"));
    assertEquals(1, attributes.getValue("department").size());
    assertEquals("genomics", attributes.getValue("department").asString(0));
  }

  @Test
  @DisplayName("reports an attribute the user does not have as absent")
  public void getAttributesReportsMissingAttributeAsAbsent() {
    Map<String, List<String>> userAttributes = new LinkedHashMap<>();
    userAttributes.put("institution", List.of("OICR", "Overture"));
    userAttributes.put("department", List.of("genomics"));
    when(user.getAttributes()).thenReturn(userAttributes);
    UserIdentity identity = new UserIdentity(realm, user);

    Attributes attributes = identity.getAttributes();

    assertFalse(attributes.exists("clearanceLevel"));
  }

  @Test
  @DisplayName("returns true when the realm has the role and the user holds it")
  public void hasRealmRoleReturnsTrueWhenUserHoldsRealmRole() {
    when(realm.getRole(REALM_ROLE_NAME)).thenReturn(curatorRealmRole);
    when(user.hasRole(curatorRealmRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasRealmRole(REALM_ROLE_NAME);

    assertTrue(hasRole);
  }

  @Test
  @DisplayName("returns false when the realm has the role but the user does not hold it")
  public void hasRealmRoleReturnsFalseWhenUserDoesNotHoldRealmRole() {
    when(realm.getRole(REALM_ROLE_NAME)).thenReturn(curatorRealmRole);
    when(user.hasRole(curatorRealmRole)).thenReturn(false);
    lenient().when(user.hasRole(heldRealmRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasRealmRole(REALM_ROLE_NAME);

    assertFalse(hasRole);
  }

  @Test
  @DisplayName("returns false without asking the user when the realm has no role of that name")
  public void hasRealmRoleReturnsFalseWithoutCheckingUserWhenRealmHasNoSuchRole() {
    when(realm.getRole(MISSING_REALM_ROLE_NAME)).thenReturn(null);
    lenient().when(user.hasRole(any())).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasRealmRole(MISSING_REALM_ROLE_NAME);

    assertFalse(hasRole);
    verify(user, never()).hasRole(any());
  }

  @Test
  @DisplayName("returns true when the client has the role and the user holds it")
  public void hasClientRoleReturnsTrueWhenUserHoldsClientRole() {
    when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    when(client.getRole(SUBMITTER_ROLE_NAME)).thenReturn(submitterClientRole);
    when(user.hasRole(submitterClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasClientRole(CLIENT_ID, SUBMITTER_ROLE_NAME);

    assertTrue(hasRole);
  }

  @Test
  @DisplayName("returns false when the client has the role but the user does not hold it")
  public void hasClientRoleReturnsFalseWhenUserDoesNotHoldClientRole() {
    when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    when(client.getRole(REVIEWER_ROLE_NAME)).thenReturn(reviewerClientRole);
    when(user.hasRole(reviewerClientRole)).thenReturn(false);
    lenient().when(user.hasRole(submitterClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasClientRole(CLIENT_ID, REVIEWER_ROLE_NAME);

    assertFalse(hasRole);
  }

  @Test
  @DisplayName("returns false when the client has no role of that name")
  public void hasClientRoleReturnsFalseWhenClientHasNoSuchRole() {
    when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    when(client.getRole(UNHELD_CLIENT_ROLE_NAME)).thenReturn(null);
    lenient().when(user.hasRole(submitterClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasClientRole(CLIENT_ID, UNHELD_CLIENT_ROLE_NAME);

    assertFalse(hasRole);
  }

  @Test
  @DisplayName("returns false when the realm has no client with that id")
  public void hasClientRoleReturnsFalseWhenRealmHasNoSuchClient() {
    when(realm.getClientByClientId(UNKNOWN_CLIENT_ID)).thenReturn(null);
    lenient().when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    lenient().when(client.getRole(SUBMITTER_ROLE_NAME)).thenReturn(submitterClientRole);
    lenient().when(user.hasRole(submitterClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasRole = identity.hasClientRole(UNKNOWN_CLIENT_ID, SUBMITTER_ROLE_NAME);

    assertFalse(hasRole);
  }

  @Test
  @DisplayName("returns true when the user holds at least one of the named client roles")
  public void hasOneClientRoleReturnsTrueWhenUserHoldsOneOfNamedRoles() {
    when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    when(client.getRole(SUBMITTER_ROLE_NAME)).thenReturn(submitterClientRole);
    when(client.getRole(REVIEWER_ROLE_NAME)).thenReturn(reviewerClientRole);
    when(user.hasRole(submitterClientRole)).thenReturn(false);
    when(user.hasRole(reviewerClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasOneRole =
        identity.hasOneClientRole(CLIENT_ID, SUBMITTER_ROLE_NAME, REVIEWER_ROLE_NAME);

    assertTrue(hasOneRole);
  }

  @Test
  @DisplayName("returns false when the user holds none of the named client roles")
  public void hasOneClientRoleReturnsFalseWhenUserHoldsNoneOfNamedRoles() {
    when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    when(client.getRole(SUBMITTER_ROLE_NAME)).thenReturn(submitterClientRole);
    when(client.getRole(REVIEWER_ROLE_NAME)).thenReturn(reviewerClientRole);
    when(user.hasRole(submitterClientRole)).thenReturn(false);
    when(user.hasRole(reviewerClientRole)).thenReturn(false);
    lenient().when(user.hasRole(auditorClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasOneRole =
        identity.hasOneClientRole(CLIENT_ID, SUBMITTER_ROLE_NAME, REVIEWER_ROLE_NAME);

    assertFalse(hasOneRole);
  }

  @Test
  @DisplayName("returns false from hasOneClientRole when the realm has no client with that id")
  public void hasOneClientRoleReturnsFalseWhenRealmHasNoSuchClient() {
    when(realm.getClientByClientId(UNKNOWN_CLIENT_ID)).thenReturn(null);
    lenient().when(realm.getClientByClientId(CLIENT_ID)).thenReturn(client);
    lenient().when(client.getRole(SUBMITTER_ROLE_NAME)).thenReturn(submitterClientRole);
    lenient().when(user.hasRole(submitterClientRole)).thenReturn(true);
    UserIdentity identity = new UserIdentity(realm, user);

    boolean hasOneRole = identity.hasOneClientRole(UNKNOWN_CLIENT_ID, SUBMITTER_ROLE_NAME);

    assertFalse(hasOneRole);
  }
}
