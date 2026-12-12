package dev.eggmasonvalue.applibrary.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OntologyTest {
    @Test
    fun `round trips edited settings and nested rules`() {
        val default = DefaultOntology.create()
        val first = default.domains.first()
        val edited =
            default.copy(
                version = 2,
                minSplitSize = 5,
                minFolderSize = 2,
                domains =
                    listOf(first.copy(pinned = true, leaves = listOf(first.leaves.first().copy(pinned = true, enabled = false)))) +
                        default.domains.drop(1).map { it.copy(enabled = false) },
            )
        val decoded = Ontology.fromJson(edited.toJson())
        assertEquals(edited, decoded)
        assertEquals(listOf(edited.domains.first()), decoded.enabledDomains())
        assertTrue(
            decoded.domains
                .first()
                .enabledLeaves()
                .isEmpty(),
        )
        assertEquals(default, Ontology.fromJson(default.toJson()))
    }

    @Test
    fun `defaults include clean general-purpose domains and leaves with unique valid IDs and criteria`() {
        val defaults = DefaultOntology.create()
        assertEquals(DefaultOntology.CURRENT_VERSION, defaults.version)
        assertEquals(5, defaults.minSplitSize)
        assertEquals(3, defaults.minFolderSize)
        assertEquals(15, defaults.domains.size)
        val ids =
            """
            banking_payments investing_markets messaging_mail telecom_isp social_forums jobs_careers
            food_groceries shopping events_services maps_navigation rides_transit video_tv music_audio sports
            news_reading_leaf games camera_photos notes_docs tasks_calendar learning ai_assistants dev_networking
            fitness_workouts medical_pharmacy passwords_auth vpn_privacy gov_id_safety launchers_theming
            wearables_hardware browsers_search utilities_system
        """.trim().split(Regex("\\s+"))
        assertEquals(ids, defaults.domains.flatMap { d -> d.leaves.map { it.id } })
        assertTrue(defaults.validate().isEmpty())
        for (domain in defaults.domains) {
            assertRules(domain.what, domain.notFor, domain.examples)
            domain.leaves.forEach { assertRules(it.what, it.notFor, it.examples) }
        }
        assertFalse(DefaultOntology.isUnmodifiedV1(defaults))
    }

    @Test
    fun `slug generation handles punctuation empty bases and suffix collisions`() {
        assertEquals("banking_payments", uniqueSlug(" Banking & PAYMENTS! ", emptySet()))
        assertEquals("banking_payments_3", uniqueSlug("Banking__Payments", setOf("banking_payments", "banking_payments_2")))
        assertEquals("category_2", uniqueSlug("🚆", setOf("category")))
    }

    @Test
    fun `category descriptions are case insensitive and omit blank clauses`() {
        val leaf = LeafSpec("wallets", "Wallets", "Send money!", " ", listOf(" PhonePe ", "", "CRED"))
        val domain = DomainSpec("finance", "Finance", "", "Stock tips.", emptyList(), leaves = listOf(leaf))
        val ontology = Ontology(domains = listOf(domain))
        assertEquals("Covers: Send money! Examples: PhonePe, CRED.", ontology.descriptionForCategoryName("wAlLeTs"))
        assertEquals("Not for: Stock tips.", ontology.descriptionForCategoryName("FINANCE"))
        assertNull(ontology.descriptionForCategoryName("missing"))
        assertEquals("", criteriaText("", "", listOf(" ")))
    }

    @Test
    fun `validation detects bad IDs blank names duplicate IDs and disabled domains`() {
        val bad = LeafSpec("Bad ID", " ", "", "", emptyList())
        val domain = DomainSpec("Bad ID", "Finance", "", "", emptyList(), enabled = false, leaves = listOf(bad))
        val ontology = Ontology(minSplitSize = 0, minFolderSize = -1, domains = listOf(domain))
        val errors = ontology.validate()
        for (part in listOf("enabled", "Invalid ID", "blank", "Duplicate ID", "split size", "folder size")) {
            assertTrue(errors.any { part in it })
        }
    }

    private fun assertRules(
        what: String,
        notFor: String,
        examples: List<String>,
    ) {
        assertFalse(what.isBlank())
        assertFalse(notFor.isBlank())
        assertTrue(examples.isNotEmpty() && examples.none { it.isBlank() })
    }
}
