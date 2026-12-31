package xyz.liecosys.papertabs.data.security

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultStateTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun waitForStart() {
        FakeAndroidKeyStore.failure = null
        waitForVault(app)
    }

    @After
    fun forget() {
        FakeAndroidKeyStore.failure = null
        LockedNoteVault.seal()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun addNote(text: String) = offMain {
        app.repository.createNewNote().also {
            app.repository.saveNote(it, "", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = text)))
        }
    }

    private fun deleteKeyFile(name: String) =
        app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()

    private fun recheck(): VaultInitState {
        forgetVault()
        return NoteCryptoVault.checkVaultState(app)
    }

    @Test
    fun everyErrorHasItsState() {
        val mismatch = listOf(
            VaultMismatchException("missing"),
            VaultException("unwrap", AEADBadTagException()),
            VaultException("unwrap", KeyPermanentlyInvalidatedException())
        )
        val transient = listOf(
            KeyStoreException("busy"),
            IOException("disk"),
            UnrecoverableKeyException("binder"),
            VaultException("unwrap", IllegalStateException("busy")),
            VaultException("Unwrapped vault master key has invalid length.")
        )
        mismatch.forEach { assertTrue("$it", vaultStateFor(it) is VaultInitState.KeystoreMismatch) }
        transient.forEach { assertTrue("$it", vaultStateFor(it) is VaultInitState.TransientError) }
        assertTrue(vaultStateFor(VaultCanaryException("bad")) is VaultInitState.CorruptCanary)
    }

    @Test
    fun missingKeyFileWithNotesIsAMismatch() {
        addNote("hello")
        waitUntil("canary") { offMain { app.database.noteDao().getVaultCanary() } != null }
        offMain { app.database.openHelper.writableDatabase.execSQL("DELETE FROM vault_canary") }
        deleteKeyFile(NoteCryptoVault.PREFS_NAME)
        assertTrue(recheck() is VaultInitState.KeystoreMismatch)
        assertEquals(null, app.getSharedPreferences(NoteCryptoVault.PREFS_NAME, 0).getString("wrapped_master_key_v3", null))
    }

    @Test
    fun missingKeyFileWithOnlyTheCanaryIsAMismatch() {
        waitUntil("canary") { offMain { app.database.noteDao().getVaultCanary() } != null }
        deleteKeyFile(NoteCryptoVault.PREFS_NAME)
        assertTrue(recheck() is VaultInitState.KeystoreMismatch)
    }

    @Test
    fun missingKeystoreEntryIsAMismatch() {
        FakeAndroidKeyStore.keys.clear()
        assertTrue(recheck() is VaultInitState.KeystoreMismatch)
    }

    @Test
    fun busyKeystoreIsTransientAndTheNextTryWorks() {
        val id = addNote("still here")
        FakeAndroidKeyStore.failure = { IllegalStateException("busy") }
        assertTrue(recheck() is VaultInitState.TransientError)
        FakeAndroidKeyStore.failure = null
        assertEquals(VaultInitState.Ready, recheck())
        assertEquals("still here", offMain { app.repository.getNoteWithLines(id) }!!.lines.single().text)
    }

    @Test
    fun lockedNotesNeverGetANewKey() {
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val id = addNote("secret")
        offMain { app.repository.setLocked(id, true) }
        LockedNoteVault.seal()
        deleteKeyFile("papertabs_locked_vault")
        assertTrue(LockedNoteVault.unseal(app) is UnsealResult.KeyLost)
        assertTrue(!LockedNoteVault.hasDataKey(app))
    }
}
