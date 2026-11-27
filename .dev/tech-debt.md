# Tech debt

## JPA entity migration: UserEntity/UserAttributeEntity → UserModel public API

standalone: no
context: public SPI migration roadmap. This is the key item that enables broad version compatibility. `ApiKeyService` (and possibly others) access `org.keycloak.models.jpa.entities.UserEntity` and `UserAttributeEntity` directly via `EntityManager`. These are KC-internal classes with no stability guarantee.

Migrate to public `UserModel` API:
- Attribute reads/writes: `user.setAttribute()`, `user.getAttributeStream()`, `user.getFirstAttribute()`
- User lookup by attribute: `session.users().searchForUserByUserAttribute(realm, attributeName, value)`

Once this is done, the plugin no longer has any hard KC version coupling and can be compiled against KC 22 and run on KC 22-26+ from the same JAR.

## Compile target: set keycloak.version to KC 17 minimum

standalone: no
context: public SPI migration roadmap. After the JPA entity migration, set `keycloak.version` in pom.xml to 17.x (the target minimum). Do not raise the minimum unless a required public API genuinely does not exist in KC 17. KC 22 was the previous compile target only because it was tested, not because earlier versions were ruled out. Also review all transitive KC BOM dependencies for anything not present in KC 17.

## Auth manager API: audit and migrate

standalone: no
context: public SPI migration roadmap. `AuthService` uses `AuthenticationManager.AuthResult` and `AppAuthManager.BearerTokenAuthenticator` from `org.keycloak.services.managers`. These sit in the services layer (not public SPI, not internal entities - somewhere in between). Verify whether KC 26 provides a public equivalent (e.g. `TokenVerifier`, `AccessToken` via `org.keycloak.TokenVerifier`). Migrate if a public path exists; document as known internal coupling if not. Either way, verify the signatures still compile against KC 22 after migration.

## Authorization SPI: audit for public equivalents

standalone: no
context: public SPI migration roadmap. Plugin uses `AuthorizationProvider`, `DefaultEvaluationContext`, and related classes from `org.keycloak.authorization.*`. The authorization SPI is more stable than the JPA entities but has been restructured. Audit whether the plugin actually needs scope evaluation at the KC layer or whether this can be handled in the plugin's own logic. If KC authorization SPI is required, confirm API stability across KC 22-26 and document the dependency. One break is already known: `UserModelIdentity` moved from `org.keycloak.authorization.common` in `keycloak-services` to `org.keycloak.authorization.identity` in `keycloak-server-spi-private` at 26.2.0, with the same constructor, so issuing fails with `NoClassDefFoundError` on 26.2.0 and later. The `Identity` interface it implements is unchanged from 17 to 26.8.2, so a plugin-owned implementation would work across the whole range.

## testcontainers-keycloak: KC 17/22/24/26 version matrix

standalone: no
context: public SPI migration roadmap. Integration tests use `com.github.dasniko:testcontainers-keycloak:3.0.0`. Expand to run tests against KC 17, KC 22, KC 24, and KC 26 containers. Use JUnit 5 parameterized tests or a Maven Surefire profile per KC version. First: verify that `dasniko/testcontainers-keycloak` supports KC 17 container images (older images may not be published). Check https://github.com/dasniko/testcontainers-keycloak for the library version that covers KC 17-26.

## JBoss resteasy dependency: review for KC Quarkus

standalone: no
context: public SPI migration roadmap. `pom.xml` includes `org.jboss.resteasy:resteasy-multipart-provider`. KC 26 (Quarkus) bundles its own RESTEasy. Verify whether this dependency is needed at compile time only (resolved by BOM) or whether it is a runtime addition. Remove if it is redundant; if it is needed, confirm it does not conflict with the KC 26 Quarkus distribution.

## Re-enable ApiKeyResourceTest (Issue #10)

standalone: no
context: public SPI migration roadmap. `ApiKeyResourceTest` is currently excluded from the Surefire run. Re-enable once the JPA entity migration compiles and the testcontainers version is updated. This is the primary integration test gate for the `check_api_key/` endpoint that Song and Score depend on; it must pass across all versions in the compatibility matrix before a release is cut.

## No release carries the compatibility work, and what runs is a snapshot

standalone: yes
context: two facts that only matter together.

`edge` is not a release in any stable sense. Every main build deletes the `edge` GitHub release and its tag and recreates them at the default branch's head, so the tag moves on every build and a local clone's copy of it goes stale silently. A local `edge` tag pointing at a commit on no branch is a symptom of that, not evidence about what is deployed: check the remote, never the clone.

And `1.0.1`, the only real release tag, predates the Keycloak 17-to-26 compatibility work entirely. Deployments run snapshot builds.

A running instance can be traced: the build writes `build.properties` with the version and commit, and the plugin logs both when Keycloak starts. Read the startup line rather than hashing the JAR in the pod.

Taken together there is no version anyone can pin that carries the compatibility fixes, so cut a release from `main` and let consumers pin that.

This also decides whether a versioning policy means anything here. A rule that consumer-affecting changes ship as a new major protects consumers who pin a range; a consumer fetching a moving tag pins nothing, so the rule is sound and unenforceable on that path until a real release exists.

## Credential handling rules for the key paths

standalone: yes
context: two requirements for how this plugin handles key material.

A log line must never interpolate a key value. Where a correlator is needed, log the stored hash or the user id. Hashing at rest only means something if every other path treats the value as a secret too, so the storage rule and the logging rule hold together or not at all.

A credential must travel in the request body rather than the query string, so it cannot reach access logs, proxies, or any intermediary that records URLs, independently of what the application itself logs.

## check_api_key makes a genuine negative easy to confuse with an absent plugin

standalone: yes
context: a fail-closed consumer treats an unvalidatable credential as no credential. That direction is safe, and nobody gains access when the endpoint goes quiet, so this is a diagnosis problem rather than a disclosure one. The cost is visibility: a user whose key silently stops resolving sees missing data, and missing data reads as absent data rather than as a fault.

The distinction exists at the protocol level and the endpoint's shape works against using it. An unknown key throws `BadRequestException`, so a genuine negative arrives as a 400 error rather than as a successful negative result; a real answer arrives as **207 Multi-Status** rather than 200, for both valid and invalid keys; and an unloaded plugin means the path is unregistered, so Keycloak itself answers 404. A consumer doing the natural thing, treating any non-2xx as "key not valid", collapses all three. Returning a negative result as a success status, and reserving error statuses for faults, would make the distinction usable rather than merely present.

**This is a property of the component rather than one defect, and the instances were found independently.** Three are the same shape, each discovered while looking at something else:

- A consumer cannot tell "no such key" from "the plugin is not answering", which is the paragraph above.
- An incompatible JAR removes the endpoint silently, so a version mismatch presents to a consumer exactly as a negative answer does.
- A format-rejected key and a key that was looked up and not found both return 400, separable only by the message body. This one defeats a test rather than a consumer: a check run with a placeholder that is not a valid UUID never reaches the database and reports the same status as one that did.

**The shared cause is that nothing in the response distinguishes a definite answer from an inability to produce one.** Fixing the status-code shape above addresses the first and the third together. The second needs the plugin to be reachable at all, so it belongs with the load-failure problem rather than here. The point of recording the pattern is that each instance was found by accident while investigating something else, which suggests the remaining ones will be too. Raised against the version-independence work rather than as part of it, since it stands whatever the compatibility matrix ends up being.

## Compatibility matrix is bounded by a guess, and the open end is the ceiling

standalone: yes
context: the roadmap's 17, 22, 24 and 26 matrix was chosen as "the likely range of installations in the wild" rather than from any deployment.

A deployment below 17 is out of scope: it predates the Quarkus distribution, so supporting it would be a second artifact, not a wider matrix. The floor stays at 17.

**The ceiling now has a real operator behind it.** Deployments run Keycloak 26, identity only, with no authorization model configured. That is the first deployment bound established from an operator rather than guessed, and it sits inside the existing matrix at the 26 end rather than past it. The matrix was written when 26 was the newest thing in view, so confirm against the actual release record whether 26 is still the ceiling before treating that as settled.

**Under identity only, minting stops and nothing else does.** The issue path is the only one that consults the authorization model, so existing keys keep validating and the services consuming them keep working. An empty scope list is refused too, so there is no unscoped-key fallback. Where identity only is wanted, configure no authorization model rather than disabling the authorization feature.

## The scope field has to parse two forms at once, and the current model constrains it tightly

standalone: yes
context: the field is to carry authorization-service scope rather than the policy scopes it holds today, and both forms coexist while Song and Score still consume the existing ones. The model constrains the format more than "a dotted string" suggests, and a new form either fits or the model changes:

- `ScopeName` rejects any value with no `.` at construction.
- It splits on the **last** dot, so a resource name may itself contain dots and only the final segment is constrained. `a.b.c.READ` parses as name `a.b.c`.
- That final segment must be `READ`, `WRITE` or `DENY`. `AccessLevel.fromValue` throws on anything else.

**`DENY` does not carry forward, and the resolution is to refuse rather than ignore.** Under a model where the consumer intersects rather than applies, a negative cannot reduce anything, so it is inert. Inert is worse than rejected: someone writes `DENY` expecting a restriction and gets none, which widens access relative to their intent. Refusing is loud and happens once; disregarding is quiet and happens on every use. Nothing is lost expressively, since an additive model states what a key may do and "everything except X" is the list without X. Not yet implemented here, and it is unsettled whether the refusal belongs in this plugin, which is where keys are actually created, or elsewhere. Do not implement on the strength of this entry alone.

**The open question is the suffix vocabulary, not the separator.** `READ` and `WRITE` are the existing access levels and do not express the distinction the narrowing feature exists for: viewing and downloading are both readerly, and collapsing them loses exactly the axis that makes a reduced-scope key worth issuing. Two shapes are available. Keeping `<resource>.<READ|WRITE>` parses today and needs nothing here, and cannot express view without download. Extending the accepted suffix set to a capability vocabulary needs a change in `AccessLevel` and `ScopeName` and is the only form that expresses the feature. Deferred deliberately on the consumer's side until that vocabulary exists, since building against a guessed vocabulary is worse than waiting.

The hazard is ordering. A stored key whose scope does not parse is unreadable rather than merely unrecognized, so the failure lands on the whole key rather than one entry. The format has to be settled before the first key is issued in it, not alongside.
