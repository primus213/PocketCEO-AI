package com.example.data.model

import java.util.Currency
import java.util.Locale

data class CountryCurrencyOption(
    val countryCode: String,
    val countryName: String,
    val currencyCode: String,
    val currencySymbol: String,
    val currencyDisplayName: String
)

data class LanguageCountryOption(
    val languageCode: String,
    val languageName: String,
    val nativeName: String,
    val countryCode: String,
    val countryName: String
)

data class LocalizedUiStrings(
    val navHome: String,
    val navFinAi: String,
    val navOperate: String,
    val navPeople: String,
    val navHub: String,
    val workspacesTitle: String,
    val walletsTitle: String,
    val newWorkspaceCta: String,
    val newWalletCta: String,
    val closingResultsTitle: String,
    val weeklyTodoTitle: String,
    val askFinLabel: String,
    val exportReportsLabel: String,
    val settingsLabel: String,
    val languageLabel: String
)

object GlobalLocaleCatalog {

    val allCountriesWithCurrencies: List<CountryCurrencyOption> by lazy {
        val map = LinkedHashMap<String, CountryCurrencyOption>()
        Locale.getISOCountries().forEach { isoCountry ->
            val locale = Locale.Builder().setRegion(isoCountry).build()
            val countryName = locale.getDisplayCountry(Locale.ENGLISH).ifBlank { isoCountry }
            val currency = runCatching { Currency.getInstance(locale) }.getOrNull()
            val code = when (isoCountry.uppercase(Locale.US)) {
                "ZW" -> "ZWG"
                else -> currency?.currencyCode ?: "USD"
            }
            val symbol = when (isoCountry.uppercase(Locale.US)) {
                "ZW" -> "ZWG"
                else -> currency?.getSymbol(locale)?.takeIf { it.isNotBlank() && it != "¤" } ?: code
            }
            val curDisplay = when (isoCountry.uppercase(Locale.US)) {
                "ZW" -> "Zimbabwe Gold / USD"
                else -> currency?.getDisplayName(Locale.ENGLISH) ?: code
            }
            map[isoCountry] = CountryCurrencyOption(
                countryCode = isoCountry,
                countryName = countryName,
                currencyCode = code,
                currencySymbol = symbol,
                currencyDisplayName = curDisplay
            )
        }
        // Always ensure Zimbabwe USD option and major reserve currencies are easy to find
        val sorted = map.values.sortedBy { it.countryName }.toMutableList()
        sorted.add(
            0,
            CountryCurrencyOption(
                countryCode = "ZW-USD",
                countryName = "Zimbabwe (US Dollar)",
                currencyCode = "USD",
                currencySymbol = "$",
                currencyDisplayName = "US Dollar in Zimbabwe"
            )
        )
        sorted
    }

    val allLanguagesByCountry: List<LanguageCountryOption> by lazy {
        val results = LinkedHashMap<String, LanguageCountryOption>()

        val curatedFeatured = listOf(
            LanguageCountryOption("en", "English", "English", "US", "United States / Global"),
            LanguageCountryOption("en-ZW", "English (Zimbabwe)", "English (Zimbabwe)", "ZW", "Zimbabwe"),
            LanguageCountryOption("sn", "Shona", "chiShona", "ZW", "Zimbabwe"),
            LanguageCountryOption("nd", "Ndebele", "isiNdebele", "ZW", "Zimbabwe"),
            LanguageCountryOption("zu", "Zulu", "isiZulu", "ZA", "South Africa"),
            LanguageCountryOption("af", "Afrikaans", "Afrikaans", "ZA", "South Africa"),
            LanguageCountryOption("sw", "Swahili", "Kiswahili", "KE", "Kenya / Tanzania"),
            LanguageCountryOption("fr", "French", "Français", "FR", "France / Francophone Africa"),
            LanguageCountryOption("pt", "Portuguese", "Português", "PT", "Portugal / Brazil / Mozambique / Angola"),
            LanguageCountryOption("es", "Spanish", "Español", "ES", "Spain / Latin America"),
            LanguageCountryOption("ar", "Arabic", "العربية", "SA", "Middle East & North Africa"),
            LanguageCountryOption("zh", "Chinese", "中文", "CN", "China"),
            LanguageCountryOption("hi", "Hindi", "हिन्दी", "IN", "India"),
            LanguageCountryOption("de", "German", "Deutsch", "DE", "Germany"),
            LanguageCountryOption("it", "Italian", "Italiano", "IT", "Italy"),
            LanguageCountryOption("ja", "Japanese", "日本語", "JP", "Japan"),
            LanguageCountryOption("ko", "Korean", "한국어", "KR", "South Korea"),
            LanguageCountryOption("ru", "Russian", "Русский", "RU", "Russia"),
            LanguageCountryOption("yo", "Yoruba", "Èdè Yorùbá", "NG", "Nigeria"),
            LanguageCountryOption("ig", "Igbo", "Asụsụ Igbo", "NG", "Nigeria"),
            LanguageCountryOption("ha", "Hausa", "Hausa", "NG", "Nigeria"),
            LanguageCountryOption("am", "Amharic", "አማርኛ", "ET", "Ethiopia")
        )
        curatedFeatured.forEach { results["${it.languageCode}_${it.countryCode}"] = it }

        Locale.getAvailableLocales().forEach { loc ->
            val lang = loc.language
            if (lang.isBlank()) return@forEach
            val tag = if (loc.country.isNotBlank()) "$lang-${loc.country}" else lang
            val countryCode = loc.country.ifBlank { "GLOBAL" }
            val key = "${tag}_${countryCode}"
            if (!results.containsKey(key)) {
                val langName = loc.getDisplayLanguage(Locale.ENGLISH).ifBlank { lang }
                val nativeName = loc.getDisplayLanguage(loc).ifBlank { langName }
                val countryName = if (loc.country.isNotBlank()) {
                    loc.getDisplayCountry(Locale.ENGLISH).ifBlank { loc.country }
                } else {
                    "International"
                }
                results[key] = LanguageCountryOption(
                    languageCode = tag,
                    languageName = langName,
                    nativeName = nativeName,
                    countryCode = countryCode,
                    countryName = countryName
                )
            }
        }

        // Include every ISO 639 language even if a specific device Locale entry wasn't enumerated
        Locale.getISOLanguages().forEach { isoLang ->
            val loc = Locale.forLanguageTag(isoLang)
            val alreadyPresent = results.values.any { it.languageCode == isoLang || it.languageCode.startsWith("$isoLang-") }
            if (!alreadyPresent) {
                val langName = loc.getDisplayLanguage(Locale.ENGLISH).ifBlank { isoLang }
                val nativeName = loc.getDisplayLanguage(loc).ifBlank { langName }
                results["${isoLang}_GLOBAL"] = LanguageCountryOption(
                    languageCode = isoLang,
                    languageName = langName,
                    nativeName = nativeName,
                    countryCode = "GLOBAL",
                    countryName = "International"
                )
            }
        }

        results.values.toList()
    }

    fun stringsFor(languageCode: String): LocalizedUiStrings {
        val base = languageCode.substringBefore("-").lowercase(Locale.US)
        return when (base) {
            "sn" -> LocalizedUiStrings(
                navHome = "Musha",
                navFinAi = "Fin AI",
                navOperate = "Basa",
                navPeople = "Vanhu",
                navHub = "Nzvimbo",
                workspacesTitle = "Nzvimbo Dzebasa",
                walletsTitle = "Zvikwama",
                newWorkspaceCta = "Gadzira Nzvimbo",
                newWalletCta = "Gadzira Chikwama",
                closingResultsTitle = "Zvabuda Mukuvhara",
                weeklyTodoTitle = "Zvokuita Zvevhiki naFin AI",
                askFinLabel = "Bvunza Fin",
                exportReportsLabel = "Tumira Magwaro",
                settingsLabel = "Zvirongwa",
                languageLabel = "Mutauro"
            )
            "nd", "zu" -> LocalizedUiStrings(
                navHome = "Ekhaya",
                navFinAi = "Fin AI",
                navOperate = "Umsebenzi",
                navPeople = "Abantu",
                navHub = "Isikhungo",
                workspacesTitle = "Izindawo Zokusebenza",
                walletsTitle = "Izikhwama",
                newWorkspaceCta = "Dala Indawo",
                newWalletCta = "Dala Isikhwama",
                closingResultsTitle = "Imiphumela Yokuvala",
                weeklyTodoTitle = "Okwenziwa Kweviki",
                askFinLabel = "Buza uFin",
                exportReportsLabel = "Khipha Imibiko",
                settingsLabel = "Izilungiselelo",
                languageLabel = "Ulimi"
            )
            "fr" -> LocalizedUiStrings(
                navHome = "Accueil",
                navFinAi = "Fin IA",
                navOperate = "Opérations",
                navPeople = "Équipe",
                navHub = "Rapports",
                workspacesTitle = "Espaces de Travail",
                walletsTitle = "Portefeuilles",
                newWorkspaceCta = "Nouvel Espace",
                newWalletCta = "Nouveau Portefeuille",
                closingResultsTitle = "Résultats de Clôture",
                weeklyTodoTitle = "Plan Hebdomadaire IA",
                askFinLabel = "Demander à Fin",
                exportReportsLabel = "Exporter Rapports",
                settingsLabel = "Paramètres",
                languageLabel = "Langue"
            )
            "es" -> LocalizedUiStrings(
                navHome = "Inicio",
                navFinAi = "Fin IA",
                navOperate = "Operar",
                navPeople = "Personas",
                navHub = "Centro",
                workspacesTitle = "Espacios de Trabajo",
                walletsTitle = "Billeteras",
                newWorkspaceCta = "Nuevo Espacio",
                newWalletCta = "Nueva Billetera",
                closingResultsTitle = "Cierre de Billetera",
                weeklyTodoTitle = "Lista Semanal IA",
                askFinLabel = "Preguntar a Fin",
                exportReportsLabel = "Exportar",
                settingsLabel = "Ajustes",
                languageLabel = "Idioma"
            )
            "pt" -> LocalizedUiStrings(
                navHome = "Início",
                navFinAi = "Fin IA",
                navOperate = "Operar",
                navPeople = "Pessoas",
                navHub = "Central",
                workspacesTitle = "Espaços",
                walletsTitle = "Carteiras",
                newWorkspaceCta = "Novo Espaço",
                newWalletCta = "Nova Carteira",
                closingResultsTitle = "Fechamento",
                weeklyTodoTitle = "Tarefas Semanais IA",
                askFinLabel = "Falar com Fin",
                exportReportsLabel = "Exportar",
                settingsLabel = "Definições",
                languageLabel = "Idioma"
            )
            "sw" -> LocalizedUiStrings(
                navHome = "Nyumbani",
                navFinAi = "Fin AI",
                navOperate = "Biashara",
                navPeople = "Watu",
                navHub = "Kituo",
                workspacesTitle = "Maeneo ya Kazi",
                walletsTitle = "Pochi za Fedha",
                newWorkspaceCta = "Unda Eneo",
                newWalletCta = "Unda Pochi",
                closingResultsTitle = "Matokeo ya Kufunga",
                weeklyTodoTitle = "Kazi za Wiki za AI",
                askFinLabel = "Uliza Fin",
                exportReportsLabel = "Hamisha Ripoti",
                settingsLabel = "Mipangilio",
                languageLabel = "Lugha"
            )
            else -> LocalizedUiStrings(
                navHome = "Home",
                navFinAi = "Fin AI",
                navOperate = "Operate",
                navPeople = "People",
                navHub = "Hub",
                workspacesTitle = "Workspaces",
                walletsTitle = "Wallets",
                newWorkspaceCta = "Create Workspace",
                newWalletCta = "Create Wallet",
                closingResultsTitle = "Post-Closing Wallet Results",
                weeklyTodoTitle = "Weekly AI Action Checklist",
                askFinLabel = "Ask Fin",
                exportReportsLabel = "Export Reports",
                settingsLabel = "Settings",
                languageLabel = "Language"
            )
        }
    }
}
