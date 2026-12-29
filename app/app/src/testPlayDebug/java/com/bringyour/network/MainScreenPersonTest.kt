package com.bringyour.network

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.bringyour.sdk.ByJwt
import com.bringyour.sdk.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

private const val NETWORK = "network"

/** One of the sdk's ids, inert on the JVM, with the text it is made of. */
@Implements(value = Id::class, isInAndroidSdk = false)
class ShadowId {
    var text = ""

    @Implementation
    fun string(): String = text

    @Implementation
    fun getIdStr(): String = text
}

/** A parsed sign-in, inert on the JVM, with the claims the main screen could take it for another's by. */
@Implements(value = ByJwt::class, isInAndroidSdk = false)
class ShadowByJwt {
    var network: Id? = null
    var user: Id? = null
    var guest = false
    var paid = false

    @Implementation
    fun getNetworkId(): Id? = network

    @Implementation
    fun getUserId(): Id? = user

    @Implementation
    fun getGuestMode(): Boolean = guest

    @Implementation
    fun getPro(): Boolean = paid
}

/** A main screen, with MainActivity's calls of MainScreens. What it built counts as the person's content. */
class PersonsScreen : ComponentActivity() {
    var built = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (leaves()) return
        if (watches) MainScreens.finishWhenAnotherSignsIn(this, signIn.map(::signedInPerson))
        built = true
    }

    override fun onStart() {
        super.onStart()
        if (built) leaves()
    }

    private fun leaves() = MainScreens.leaveAnotherPersons(
        this,
        signedInPerson(signIn.value),
        mainScreen = { Intent(this, PersonsScreen::class.java) },
        refused = { throw it },
    )

    companion object {
        val signIn = MutableStateFlow<ByJwt?>(null)
        var watches = true
    }
}

/** A payment sheet, which a library starts and which doesn't know the app's people. */
class OpenSheet : ComponentActivity()

/**
 * A main screen shows one person: a sign-in link's "Switch account" left the
 * last person's under the next one's, a Back away (MainScreens).
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    application = Application::class,
    instrumentedPackages = ["go.", "com.bringyour.sdk."],
    shadows = [ShadowId::class, ShadowByJwt::class],
)
class MainScreenPersonTest {

    private fun id(text: String) = Id().also { Shadow.extract<ShadowId>(it).text = text }

    private fun signIn(user: String, network: String = NETWORK, guest: Boolean = false, pro: Boolean = false) = ByJwt().also {
        Shadow.extract<ShadowByJwt>(it).apply {
            this.network = id(network)
            this.user = id(user)
            this.guest = guest
            this.paid = pro
        }
    }

    private fun nextStart(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    // Activity.setVisible, which the system asks before it shows a started screen's window
    private fun letsItsWindowShow(screen: Activity): Boolean = ReflectionHelpers.getField(screen, "mVisibleFromClient")

    private fun requireHandedOver(screen: PersonsScreen) {
        assertTrue(screen.isFinishing)
        val next = nextStart()!!
        assertEquals(PersonsScreen::class.java.name, next.component?.className)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK, next.flags)
    }

    @Before
    fun signInTheFirst() {
        PersonsScreen.watches = true
        PersonsScreen.signIn.value = signIn("a")
    }

    // the screen under the sign-in screen that the link opened
    @Test
    fun aScreenThatIsAwayEndsAsAnotherSignsIn() {
        // of the same network too, as in a team
        for (next in listOf(signIn("b"), signIn("b", network = "another"), signIn("a", network = "another"))) {
            signInTheFirst()
            val controller = Robolectric.buildActivity(PersonsScreen::class.java).setup().pause().stop()
            PersonsScreen.signIn.value = null
            assertFalse("signed out alone", controller.get().isFinishing)
            PersonsScreen.signIn.value = next
            assertTrue(controller.get().isFinishing)
            assertNull("nothing starts while the user is elsewhere", nextStart())
        }
    }

    // in split screen, or under a translucent one: the sign-in starts the next main screen
    @Test
    fun aScreenInViewEndsAsAnotherSignsIn() {
        val controller = Robolectric.buildActivity(PersonsScreen::class.java).setup().pause()
        PersonsScreen.signIn.value = null
        PersonsScreen.signIn.value = signIn("b")
        assertTrue(controller.get().isFinishing)
        assertNull(nextStart())
    }

    // the stored sign-in doesn't parse: nobody can tell whose the device is
    @Test
    fun aPersonsScreenDoesNotOpenForOneWhoCannotBeRead() {
        val controller = Robolectric.buildActivity(PersonsScreen::class.java).setup()
        PersonsScreen.signIn.value = null
        assertFalse("it was in use", controller.get().isFinishing)
        controller.pause().stop().restart()
        assertFalse("the system shows its window", letsItsWindowShow(controller.get()))
        requireHandedOver(controller.get())

        // the new screen is nobody's, and stays
        val next = Robolectric.buildActivity(PersonsScreen::class.java).setup()
        next.pause().stop().restart().resume()
        assertTrue(next.get().built)
        assertFalse(next.get().isFinishing)
        assertNull(nextStart())
        // until someone can be read, whose it is then
        PersonsScreen.signIn.value = signIn("a")
        assertFalse(next.get().isFinishing)
        PersonsScreen.signIn.value = null
        PersonsScreen.signIn.value = signIn("b")
        assertTrue(next.get().isFinishing)
    }

    @Test
    fun aScreenThatStartsUnderAnotherShowsNothingAndHandsOver() {
        PersonsScreen.watches = false
        val controller = Robolectric.buildActivity(PersonsScreen::class.java).setup().pause().stop()
        assertTrue(letsItsWindowShow(controller.get()))
        PersonsScreen.signIn.value = signIn("b")
        controller.restart()
        assertFalse("the system shows its window", letsItsWindowShow(controller.get()))
        requireHandedOver(controller.get())
    }

    // the system makes it again with the last person's saved state
    @Test
    fun aScreenMadeAgainInANewProcessKnowsWhoseItIs() {
        val saved = Bundle()
        Robolectric.buildActivity(PersonsScreen::class.java).setup().pause().stop().saveInstanceState(saved)
        // a screen takes its state out of the bundle it is given
        val theirs = Robolectric.buildActivity(PersonsScreen::class.java).create(saved.deepCopy()).get()
        assertTrue(theirs.built)
        assertFalse(theirs.isFinishing)
        PersonsScreen.signIn.value = signIn("b")
        val anothers = Robolectric.buildActivity(PersonsScreen::class.java).create(saved.deepCopy()).get()
        // the system starts no screen that was finished as it was created, so there is no window to hide
        assertFalse(anothers.built)
        requireHandedOver(anothers)
    }

    // a renewed token, a plan bought, a guest who added a sign-in, and the same account signed in again
    @Test
    fun theSamePersonsScreenStays() {
        val guest = signIn("a", guest = true)
        for ((from, to) in listOf(
            signIn("a") to signIn("a"),
            signIn("a") to signIn("a", pro = true),
            guest to signIn("a"),
        )) {
            PersonsScreen.signIn.value = from
            val controller = Robolectric.buildActivity(PersonsScreen::class.java).setup()
            PersonsScreen.signIn.value = to
            controller.pause().stop()
            PersonsScreen.signIn.value = from
            PersonsScreen.signIn.value = null
            PersonsScreen.signIn.value = to
            controller.restart().resume().visible()
            assertFalse(controller.get().isFinishing)
            assertTrue(letsItsWindowShow(controller.get()))
            assertNull(nextStart())
        }
    }

    private fun watchingSheets(test: () -> Unit) {
        val application = RuntimeEnvironment.getApplication()
        val screens = PaymentScreens(PersonsScreen.signIn.map(::signedInPerson)) { it is OpenSheet }
        application.registerActivityLifecycleCallbacks(screens)
        try {
            test()
        } finally {
            application.unregisterActivityLifecycleCallbacks(screens)
        }
    }

    @Test
    fun aPaymentSheetEndsAsAnotherSignsInAndNoOtherScreenDoes() {
        watchingSheets {
            PersonsScreen.watches = false
            val sheet = Robolectric.buildActivity(OpenSheet::class.java).setup().pause()
            val another = Robolectric.buildActivity(PersonsScreen::class.java).setup().pause()
            // a renewed token and a plan bought are the same person's
            PersonsScreen.signIn.value = signIn("a", pro = true)
            PersonsScreen.signIn.value = null
            assertFalse(sheet.get().isFinishing)
            PersonsScreen.signIn.value = signIn("b")
            assertTrue(sheet.get().isFinishing)
            assertFalse(another.get().isFinishing)
        }
    }

    // in a new process the sheet stands before anyone's sign-in is read
    @Test
    fun aPaymentSheetMadeAgainInANewProcessKnowsWhoseItIs() {
        watchingSheets {
            val saved = Bundle()
            Robolectric.buildActivity(OpenSheet::class.java).setup().pause().stop().saveInstanceState(saved)
            PersonsScreen.signIn.value = null
            val sheet = Robolectric.buildActivity(OpenSheet::class.java).create(saved.deepCopy()).get()
            PersonsScreen.signIn.value = signIn("a")
            assertFalse(sheet.isFinishing)
            PersonsScreen.signIn.value = signIn("b")
            assertTrue(sheet.isFinishing)
            assertTrue(Robolectric.buildActivity(OpenSheet::class.java).create(saved.deepCopy()).get().isFinishing)
        }
    }

    @Test
    fun aPersonIsOneUserOfOneNetwork() {
        assertNull(signedInPerson(null))
        assertEquals(signedInPerson(signIn("a", guest = true)), signedInPerson(signIn("a", pro = true)))
        assertNotEquals(signedInPerson(signIn("a")), signedInPerson(signIn("b")))
        assertNotEquals(signedInPerson(signIn("a")), signedInPerson(signIn("a", network = "another")))
    }
}
