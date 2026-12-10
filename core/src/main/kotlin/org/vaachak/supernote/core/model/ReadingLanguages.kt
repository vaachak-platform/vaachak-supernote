package org.vaachak.supernote.core.model

/** A book language, keyed by its BCP 47 primary subtag. The same list as Leisure Vaachak. */
data class ReadingLanguage(val code: String, val englishName: String, val nativeName: String) {
    /** Label for lists, such as "Hindi · हिन्दी". */
    val label: String
        get() = if (englishName == nativeName) englishName else "$englishName · $nativeName"
}

/** Languages that books can be read in. The app's own text stays in English. */
object ReadingLanguages {
    val supported: List<ReadingLanguage> = listOf(
        ReadingLanguage("en", "English", "English"),
        ReadingLanguage("hi", "Hindi", "हिन्दी"),
        ReadingLanguage("mr", "Marathi", "मराठी"),
        ReadingLanguage("sa", "Sanskrit", "संस्कृतम्"),
        ReadingLanguage("gu", "Gujarati", "ગુજરાતી"),
        ReadingLanguage("bn", "Bengali", "বাংলা"),
        ReadingLanguage("ta", "Tamil", "தமிழ்"),
        ReadingLanguage("te", "Telugu", "తెలుగు")
    )
}
