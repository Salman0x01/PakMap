package pk.pakmap.feature.navigation

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import pk.pakmap.core.location.LatLon
import java.io.File

/**
 * Real routing on the Pakistan tiles in data/out/routing/segments4.
 * Skipped automatically when that data isn't present (e.g. on CI without the download).
 */
class BRouterPakistanTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").exists() }
    private val segments = root?.let { File(it, "data/out/routing/segments4") }
    private val profileDir = File("src/main/assets/brouter/profiles2").absoluteFile

    private fun runner(): BRouterRunner {
        assumeTrue("routing tiles not downloaded", segments?.listFiles()?.any { it.name.endsWith(".rd5") } == true)
        return BRouterRunner(
            listOf(File(profileDir, "car-fast.brf"), File(profileDir, "car-eco.brf")),
            segments!!,
            memoryClassMb = 96, // like a 1 GB head unit (128 MB heap * 3/4)
        )
    }

    private fun route(from: LatLon, to: LatLon, label: String): Route {
        val t0 = System.currentTimeMillis()
        val r = runner().route(listOf(from, to), RouteEngine.Options())
        println("%s: %.0f km, %.1f h, %d maneuvers, %d ms".format(
            label, r.totalDistanceM / 1000, r.totalTimeS / 3600, r.maneuvers.size, System.currentTimeMillis() - t0))
        return r
    }

    @Test
    fun `routes across Lahore with turn instructions`() {
        // Mall Road (GPO) -> Liberty Market, Gulberg
        val r = route(LatLon(31.5675, 74.3110), LatLon(31.5105, 74.3446), "Lahore city")
        assertTrue(r.totalDistanceM in 6_000.0..15_000.0)
        assertTrue(r.maneuvers.size >= 3)
    }

    @Test
    fun `routes Lahore to Multan`() {
        val r = route(LatLon(31.5204, 74.3587), LatLon(30.1575, 71.4752), "Lahore->Multan")
        assertTrue(r.totalDistanceM in 300_000.0..420_000.0)
    }

    @Test
    fun `routes along Warsak Road, Peshawar`() {
        // Faqeer Kalay (city end of Warsak Road) -> Mathra
        val r = route(LatLon(34.0479, 71.5209), LatLon(34.1037, 71.4759), "Warsak Road")
        assertTrue(r.totalDistanceM in 6_000.0..14_000.0)
        assertTrue(r.maneuvers.isNotEmpty())
    }

    @Test
    fun `routes Peshawar to Islamabad`() {
        val r = route(LatLon(34.0151, 71.5249), LatLon(33.6844, 73.0479), "Peshawar->Islamabad")
        assertTrue(r.totalDistanceM in 150_000.0..230_000.0)
    }

    @Test
    fun `falls back when fastest profile fails (Lahore to Islamabad)`() {
        val r = route(LatLon(31.5204, 74.3587), LatLon(33.6844, 73.0479), "Lahore->Islamabad")
        assertTrue(r.totalDistanceM in 260_000.0..420_000.0)
    }
}
