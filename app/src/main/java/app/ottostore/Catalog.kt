package app.ottostore

/**
 * The apps Ottostore knows about. To add an app, add one line.
 *
 * Each app must live in a public GitHub repo whose releases carry `app.json` and the APK
 * (see README.md for the format).
 */
val CATALOG = listOf(
    CatalogApp("Shiori", "Andrewfpai/shiori", "app.shiori", "A calm library for your reports, research and notes."),
    CatalogApp("Mossle", "Andrewfpai/Mossle", "com.personal.finance", "Your money, kept on your phone."),
    CatalogApp("OttoHSK Tones", "Andrewfpai/OttoTones", "com.ottohsk.tones", "Say a word, see your pitch, fix your Mandarin tones."),
    CatalogApp("Ottostore", "Andrewfpai/Ottostore", "app.ottostore", "This store."),
)

data class CatalogApp(
    val name: String,
    /** GitHub "owner/repo". */
    val repo: String,
    val packageName: String,
    val description: String,
)
