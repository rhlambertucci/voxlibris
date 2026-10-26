package br.com.voxlibris.access

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ProviderAccessTest {
    @Test fun providerFailureRemainsVisibleAfterReturningToTheApp() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider().apply { exchangeFailure = AccessProblem.ATTEMPT_EXPIRED }
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        val failure = access.state.value.message
        assertTrue(failure!!.contains("expirou"))
        access.load() // foreground resume inspects local validity without hiding the recovery action
        assertEquals(failure, access.state.value.message)
    }

    @Test fun anUnreadableVaultDoesNotKeepAdvertisingThePreviouslyLoadedSession() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        store.failReads = true
        access.load()
        assertEquals(AccessStatus.UNAVAILABLE, access.state.value.status)
        val beforeConnect = provider.operations.toList()
        assertNull(access.connect())
        assertEquals(beforeConnect, provider.operations)
    }
    @Test fun overlappingRenewalsDoNotSpendARotatingTokenTwice() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        provider.renewGate = CompletableDeferred()
        val first = async { access.renew() }
        runCurrent()
        assertTrue(access.state.value.busy)
        access.renew()
        provider.renewGate!!.complete(Unit)
        first.await()
        assertEquals(1, provider.operations.count { it.startsWith("renew:") })
        assertEquals("rotated-refresh-test", store.record!!.credentials!!.refreshToken)
    }

    @Test fun anIssuedRegistrationIsRecoverableWhenSavingTheBrowserReturnFails() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect()
        store.failWrites = true
        access.awaitReturn()
        assertEquals(AccessStatus.UNAVAILABLE, access.state.value.status)
        store.failWrites = false
        access.load()
        assertEquals(AccessStatus.DISCONNECTED, access.state.value.status)
        assertEquals("issued-test-client", store.record!!.registration!!.clientId)
        assertNotNull(access.connect())
    }

    @Test fun anExpiredAuthorizationCodeCanBeRetriedWithTheIssuedRegistration() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn()
        provider.exchangeFailure = AccessProblem.ATTEMPT_EXPIRED
        access.complete()
        assertEquals(AccessStatus.DISCONNECTED, access.state.value.status)
        assertTrue(access.state.value.message!!.contains("expirou"))
        assertEquals("issued-test-client", store.record!!.registration!!.clientId)
        provider.exchangeFailure = null
        access.connect(); access.awaitReturn(); access.complete()
        assertEquals(AccessStatus.CONNECTED, access.state.value.status)
    }
    @Test fun temporaryRenewalAndRevocationFailuresKeepCredentialsButEndedSessionsRequireSignIn() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        provider.failure = AccessProblem.NETWORK
        access.renew()
        assertEquals(AccessStatus.CONNECTED, access.state.value.status)
        assertTrue(access.state.value.message!!.contains("internet"))
        access.revoke()
        assertTrue(access.state.value.hasCredentials)
        assertTrue(access.state.value.message!!.contains("não confirmada"))
        provider.failure = AccessProblem.SESSION_ENDED
        access.renew()
        assertEquals(AccessStatus.DISCONNECTED, access.state.value.status)
        assertNull(store.record!!.credentials)
        assertNotNull(store.record!!.registration)
    }

    @Test fun aFailedRotatedTokenWriteCanBeRetriedWithoutRenewingTheOldTokenAgain() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        store.failWrites = true
        access.renew()
        assertEquals(AccessStatus.UNAVAILABLE, access.state.value.status)
        val beforeRetry = provider.operations.toList()
        store.failWrites = false
        access.load()
        assertEquals(AccessStatus.CONNECTED, access.state.value.status)
        assertEquals("rotated-refresh-test", store.record!!.credentials!!.refreshToken)
        assertEquals(beforeRetry, provider.operations)
    }

    @Test fun identityMismatchAndCancellationNeverReplaceAnExistingConnection() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        provider.subject = "another-subject"
        access.connect(); access.awaitReturn(); access.complete()
        assertEquals("subject-test", store.record!!.credentials!!.subject)
        assertTrue(access.state.value.message!!.contains("validado"))
        access.connect(); access.cancel(); access.complete()
        assertEquals("subject-test", store.record!!.credentials!!.subject)
    }

    @Test fun identityWithoutPlanPermissionIsSignedInButCannotUseOnlineAi() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider().apply { scopes = setOf("openid"); refreshToken = null }
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        assertEquals(AccessStatus.PLAN_DISABLED, access.state.value.status)
        assertTrue(access.state.value.hasCredentials)
        assertFalse(access.state.value.canRenew)
        val before = provider.operations.toList()
        access.renew()
        assertEquals(before, provider.operations)
        assertTrue(access.state.value.message!!.contains("Continuar com ChatGPT"))
        access.revoke()
        assertEquals(before, provider.operations)
        assertTrue(access.state.value.message!!.contains("configurações do ChatGPT"))
    }
    @Test fun revocationAndLocalRemovalAreDistinctAndKeepTheRegistrationForReconnection() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        val host = store.record!!.hostId
        access.revoke()
        assertEquals(AccessStatus.DISCONNECTED, access.state.value.status)
        assertNull(store.record!!.credentials)
        assertTrue(access.state.value.message!!.contains("confirmada"))
        access.connect(); access.awaitReturn(); access.complete()
        val beforeRemoval = provider.operations.toList()
        access.removeLocal()
        assertEquals(beforeRemoval, provider.operations)
        assertNull(store.record!!.credentials)
        assertEquals(host, store.record!!.hostId)
        assertEquals("subject-test", store.record!!.registration!!.subject)
        assertTrue(access.state.value.message!!.contains("não revoga"))
    }
    @Test fun expiryIsLocalAndRenewalRotatesTheSavedSessionWithoutInference() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        var now = 1_000L
        val access = ProviderAccess(store, provider) { now }
        access.load(); access.connect(); access.awaitReturn(); access.complete()
        now = 6_000L
        access.load()
        assertEquals(AccessStatus.EXPIRED, access.state.value.status)
        assertEquals(listOf("authorize", "exchange"), provider.operations)
        access.renew()
        assertEquals(AccessStatus.CONNECTED, access.state.value.status)
        assertEquals("rotated-refresh-test", store.record!!.credentials!!.refreshToken)
        assertEquals(listOf("authorize", "exchange", "renew:refresh-test"), provider.operations)
    }
    @Test fun connectingRequiresTheBrowserReturnAndExplicitCompletionAndSurvivesReopening() = runTest {
        val store = MemoryCredentials()
        val provider = ControlledProvider()
        val access = ProviderAccess(store, provider) { 1_000L }
        access.load()
        assertEquals(AccessStatus.DISCONNECTED, access.state.value.status)
        assertTrue(provider.operations.isEmpty())
        assertEquals("https://provider.test/authorize", access.connect())
        assertEquals(AccessStatus.WAITING, access.state.value.status)
        access.awaitReturn()
        assertEquals(AccessStatus.RETURNED, access.state.value.status)
        assertEquals(listOf("authorize"), provider.operations)
        access.complete()
        assertEquals(AccessStatus.CONNECTED, access.state.value.status)
        assertEquals("leitor@example.test", access.state.value.email)
        val reopened = ProviderAccess(store, provider) { 1_000L }
        reopened.load()
        assertEquals(AccessStatus.CONNECTED, reopened.state.value.status)
        assertEquals(listOf("authorize", "exchange"), provider.operations)
    }
}

private class MemoryCredentials : CredentialStore {
    var record: AccessRecord? = null
    var failWrites = false
    var failReads = false
    override suspend fun read(): AccessRecord? {
        if (failReads) throw java.io.IOException("controlled read failure")
        return record
    }
    override suspend fun write(record: AccessRecord) {
        if (failWrites) throw java.io.IOException("controlled storage failure")
        this.record = record
    }
    override suspend fun erase() { record = null }
}

private class ControlledProvider : AccessProvider {
    val operations = mutableListOf<String>()
    var failure: AccessProblem? = null
    var exchangeFailure: AccessProblem? = null
    var renewGate: CompletableDeferred<Unit>? = null
    var subject = "subject-test"
    var scopes = setOf("chatgpt.tokens.use.direct", "resource.invoke")
    var refreshToken: String? = "refresh-test"
    override suspend fun authorize(hostId: String, registration: Registration?): SignInAttempt {
        operations += "authorize"
        return object : SignInAttempt {
            override val url = "https://provider.test/authorize"
            override val clientId = "issued-test-client"
            override suspend fun awaitReturn() {}
            override suspend fun exchange(): Credentials {
                operations += "exchange"
                exchangeFailure?.let { throw ProviderFailure(it) }
                return Credentials("access-test", refreshToken, "id-test", subject, "leitor@example.test", 5_000L, scopes)
            }
            override fun close() {}
        }
    }
    override suspend fun renew(registration: Registration, credentials: Credentials): Credentials {
        operations += "renew:${credentials.refreshToken}"
        renewGate?.await()
        failure?.let { throw ProviderFailure(it) }
        return credentials.copy(accessToken = "rotated-access-test", refreshToken = "rotated-refresh-test", expiresAt = 10_000L)
    }
    override suspend fun revoke(registration: Registration, credentials: Credentials) {
        operations += "revoke"
        failure?.let { throw ProviderFailure(it) }
    }
}
