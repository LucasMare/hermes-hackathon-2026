package com.cliperoo.app.core

import com.cliperoo.app.BuildConfig
import com.cliperoo.app.data.*
import com.cliperoo.app.wellbeing.DemoWellbeing
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccountSessionTest {
    @Test fun failedSwitchRetainsOriginalAndOtherAccountNeverInheritsItsPaper() = runBlocking {
        if (!BuildConfig.DEBUG) return@runBlocking
        val backend = InMemorySocialBackend(InMemoryFirebaseStore(), "first")
        var authenticated = "first"
        val app = AppController(object : LocalStore {
            override fun load() = LocalState()
            override fun save(state: LocalState) = Unit
        }, DemoWellbeing(), FirebaseSocialGateway(backend))

        val session = app.session
        session.signIn()
        app.name("First account")
        app.toggleSticker("moon")
        session.saveProfile()
        session.replaceIdentity("", { authenticated }) {
            throw SocialException.NotAuthenticated("Invalid credentials")
        }
        assertEquals("first", app.state.value.profile.id)
        assertEquals("First account", app.state.value.profile.name)
        assertEquals("Invalid credentials", session.state.value.error)
        session.replaceIdentity("Second account", { authenticated }) {
            authenticated = "second"
            backend.switchToForTest(authenticated)
            authenticated
        }
        assertEquals("second", app.state.value.profile.id)
        assertEquals("Second account", app.state.value.profile.name)
        assertTrue(app.state.value.profile.paper.stickers.isEmpty())
        assertTrue(app.state.value.archive.isEmpty())
        session.writeInspectorProfile(Profile(id = "first", name = "Illegal overwrite"))
        assertNotNull(session.state.value.error)
        session.writeInspectorProfile(Profile(id = "second"))
        assertNull(session.state.value.error)
        assertEquals("second", app.state.value.profile.id)
        assertEquals("", app.state.value.profile.name)
        session.replaceIdentity("", { authenticated }) {
            authenticated = "first"
            backend.switchToForTest(authenticated)
            authenticated
        }
        assertEquals("First account", app.state.value.profile.name)
        assertEquals("moon", app.state.value.profile.paper.stickers.single().id)
    }
}
