package com.bringyour.network.ui

import java.io.File
import java.net.URLClassLoader
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Route.fromString's table (RouteLookup.kt), and the app's navigation without
 * kotlin-reflect (cause A21: the lookup read Route's sealed subclasses through
 * kotlin-reflect on the main thread at every destination change, and the first
 * read took seconds on slow phones).
 *
 * Route's sealed serializer lists every subclass, IntroRoute's pages included,
 * so a route missing from the table fails here. A route's name in these tests
 * is its serial name, which type-safe navigation builds the destination's
 * route string from. JVM only; no device.
 */
class RouteLookupTest {

    // every Route subclass's descriptor: the sealed serializer's element 1
    // ("value") has one element per subclass
    private fun routeDescriptors(): List<SerialDescriptor> {
        val value = Route.serializer().descriptor.getElementDescriptor(1)
        return (0 until value.elementsCount).map { value.getElementDescriptor(it) }
    }

    private fun objectRouteNames(): List<String> =
        routeDescriptors().filter { it.kind == StructureKind.OBJECT }.map { it.serialName }

    // the route's serial name, by the sealed serializer
    private fun serialNameOf(route: Route): String =
        Json.encodeToJsonElement(Route.serializer(), route).jsonObject.getValue("type").jsonPrimitive.content

    @Test
    fun everyObjectRouteLooksUpAsItself() {
        val names = objectRouteNames()
        // the pages of the onboarding (IntroRoute) are Routes too
        assertTrue(names.contains(IntroRoute.IntroductionOffer.serializer().descriptor.serialName))
        assertTrue(names.contains(Route.Connect.serializer().descriptor.serialName))
        for (name in names) {
            val route = Route.fromString(name)
            assertNotNull("no route for $name", route)
            assertEquals(name, serialNameOf(route!!))
            assertEquals(route, IntroRoute.fromString(name))
        }
    }

    @Test
    fun aDataClassRouteLooksUpAsNull() {
        val names = routeDescriptors().filter { it.kind != StructureKind.OBJECT }.map { it.serialName }
        // LicenseDetail, ContractStats, TransportSettings, and the sidecar's CalendarSetAgain, WaitingApproval, AlarmedDevice, DeviceApproval, TakeBack, StorageMove, CloudSetup, CloudMachines, NetworkShares, ServiceAsked, NameCase, NameReport and NameAddresses
        assertEquals(16, names.size)
        for (name in names) {
            assertNull(Route.fromString(name))
            assertNull(Route.fromString("$name/{index}"))
            assertNull(Route.fromString("$name?provider={provider}"))
        }
    }

    @Test
    fun aContainerNamesItselfNotItsFirstScreen() {
        assertEquals(Route.ConnectContainer, Route.fromString(Route.ConnectContainer.serializer().descriptor.serialName))
        assertEquals(Route.Connect, Route.fromString(Route.Connect.serializer().descriptor.serialName))
        assertEquals(Route.AccountContainer, Route.fromString(Route.AccountContainer.serializer().descriptor.serialName))
        assertEquals(Route.Account, Route.fromString(Route.Account.serializer().descriptor.serialName))
    }

    @Test
    fun aStringThatNamesNoRouteLooksUpAsNull() {
        assertNull(Route.fromString(""))
        assertNull(Route.fromString("com.bringyour.network.ui.Route.Missing"))
        assertNull(Route.fromString("Connect"))
    }

    /**
     * The root cause: the lookup answers every object route with kotlin-reflect
     * absent from the class path. The routes load in a class loader of their
     * own, from the test class path without kotlin-reflect's jar. A lookup
     * that reads a KClass's subclasses or name through kotlin-reflect fails
     * there (KotlinReflectionNotSupportedError, which the old lookup turned
     * into null).
     */
    @Test
    fun theLookupNeedsNoKotlinReflect() {
        val classPath = System.getProperty("java.class.path").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotEmpty() }
        val withoutReflect = classPath.filter { !File(it).name.startsWith("kotlin-reflect") }
        assertTrue("kotlin-reflect is not on the test class path", withoutReflect.size < classPath.size)

        val urls = withoutReflect.map { File(it).toURI().toURL() }.toTypedArray()
        // the JDK's platform class loader, by name: android.jar, which the unit
        // tests compile against, has no ClassLoader.getPlatformClassLoader
        val platform = ClassLoader::class.java.getMethod("getPlatformClassLoader").invoke(null) as ClassLoader
        URLClassLoader(urls, platform).use { loader ->
            assertThrows(ClassNotFoundException::class.java) {
                loader.loadClass("kotlin.reflect.full.KClasses")
            }
            val companion = loader.loadClass("com.bringyour.network.ui.Route").getField("Companion").get(null)
            val fromString = companion.javaClass.getMethod("fromString", String::class.java)
            for (name in objectRouteNames()) {
                val route = fromString.invoke(companion, name)
                assertNotNull("no route for $name without kotlin-reflect", route)
                assertEquals(Route.fromString(name)!!.javaClass.name, route!!.javaClass.name)
            }
        }
    }

    /**
     * No app code reads a KClass through kotlin-reflect: navigation reads
     * route names from the routes' serializers (RouteLookup.kt, the intro
     * pages' names). kotlin-reflect is on the app's class path, so a KClass's
     * name, subclasses or object instance load and run kotlin-reflect on the
     * calling thread, usually the main thread. Comments are not read; a
     * Java class's name (javaClass.simpleName) is plain Java and allowed.
     */
    @Test
    fun noAppCodeReadsKotlinReflect() {
        val forbidden = listOf(
            ".qualifiedName",
            "::class.simpleName",
            ".sealedSubclasses",
            ".objectInstance",
            "kotlin.reflect.full",
            "kotlin.reflect.jvm",
        )
        // every source set the app builds from (main and the flavors), not the tests'
        val sources = File("src").listFiles().orEmpty()
            .filter { set -> listOf("test", "androidTest", "acceptance").none { set.name.startsWith(it) } }
            .flatMap { set -> set.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        assertTrue(sources.any { it.name == "MainNavViewModel.kt" })
        val found = sources.flatMap { file ->
            val code = file.readText()
                .replace(Regex("""/\*[\s\S]*?\*/"""), "")
                .replace(Regex("""//[^\n]*"""), "")
            forbidden.filter { code.contains(it) }.map { "${file.path}: $it" }
        }
        assertEquals(emptyList<String>(), found)
    }
}
