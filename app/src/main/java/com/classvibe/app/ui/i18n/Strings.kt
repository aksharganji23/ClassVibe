package com.classvibe.app.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf

/** 🌐 "en", "te" (తెలుగు) or "hi" (हिन्दी). */
val LocalLanguage = compositionLocalOf { "en" }

/** 👩‍🏫 True in teacher mode – labels switch from "Attended" to "Taken" etc. */
val LocalTeacher = compositionLocalOf { false }

/**
 * Small built-in dictionary: the English text is the key. Anything not listed stays English,
 * so a missing translation never breaks a screen. Emoji at the start are kept as they are.
 */
object Strings {
    // English → Telugu, Hindi
    private val T: Map<String, Pair<String, String>> = mapOf(
        // dock / navigation
        "Today" to ("ఈరోజు" to "आज"),
        "Timetable" to ("టైమ్‌టేబుల్" to "टाइमटेबल"),
        "Exams" to ("పరీక్షలు" to "परीक्षाएँ"),
        "Stats" to ("గణాంకాలు" to "आँकड़े"),
        "Training" to ("ట్రైనింగ్" to "ट्रेनिंग"),
        "Calendar" to ("క్యాలెండర్" to "कैलेंडर"),
        "Settings" to ("సెట్టింగ్స్" to "सेटिंग्स"),
        // today / class cards
        "TODAY'S CLASSES" to ("ఈరోజు క్లాసులు" to "आज की क्लासें"),
        "TODAY'S TEACHING" to ("ఈరోజు బోధన" to "आज का पढ़ाना"),
        "classes" to ("క్లాసులు" to "क्लासें"),
        "left" to ("మిగిలాయి" to "बाकी"),
        "In Progress" to ("జరుగుతోంది" to "चल रही है"),
        "Upcoming" to ("రాబోతోంది" to "आने वाली"),
        "Done" to ("అయిపోయింది" to "हो गई"),
        "Cancelled" to ("రద్దు" to "रद्द"),
        "Attended" to ("హాజరయ్యాను" to "उपस्थित"),
        "Missed" to ("మిస్ అయ్యాను" to "छूट गई"),
        "Taken" to ("తీసుకున్నాను" to "ली गई"),
        "Not taken" to ("తీసుకోలేదు" to "नहीं ली"),
        "Free period" to ("ఫ్రీ పీరియడ్" to "खाली पीरियड"),
        "No classes today" to ("ఈరోజు క్లాసులు లేవు" to "आज कोई क्लास नहीं"),
        "Lecture" to ("లెక్చర్" to "लेक्चर"),
        "Lab" to ("ల్యాబ్" to "लैब"),
        "Tutorial" to ("ట్యుటోరియల్" to "ट्यूटोरियल"),
        "Room changed today" to ("ఈరోజు రూమ్ మారింది" to "आज कमरा बदला"),
        "Add exam for this subject" to ("ఈ సబ్జెక్ట్‌కి పరీక్ష జోడించు" to "इस विषय की परीक्षा जोड़ें"),
        "Tell my class" to ("నా క్లాస్‌కి చెప్పు" to "मेरी क्लास को बताओ"),
        // settings sections
        "About" to ("గురించి" to "जानकारी"),
        "Updates & data" to ("అప్‌డేట్స్ & డేటా" to "अपडेट और डेटा"),
        "Appearance" to ("రూపం" to "दिखावट"),
        "Placement training" to ("ప్లేస్‌మెంట్ ట్రైనింగ్" to "प्लेसमेंट ट्रेनिंग"),
        "Semester & holidays" to ("సెమిస్టర్ & సెలవులు" to "सेमेस्टर और छुट्टियाँ"),
        "Feedback" to ("ఫీడ్‌బ్యాక్" to "फ़ीडबैक"),
        "Messages" to ("మెసేజెస్" to "संदेश"),
        "Backup & sharing" to ("బ్యాకప్ & షేరింగ్" to "बैकअप और शेयरिंग"),
        "Semester calendar" to ("సెమిస్టర్ క్యాలెండర్" to "सेमेस्टर कैलेंडर"),
        "Exam reminders" to ("పరీక్ష రిమైండర్లు" to "परीक्षा रिमाइंडर"),
        "Class reminders" to ("క్లాస్ రిమైండర్లు" to "क्लास रिमाइंडर"),
        "Timetables" to ("టైమ్‌టేబుల్స్" to "टाइमटेबल"),
        "Weekend prep" to ("వీకెండ్ ప్రిపరేషన్" to "वीकेंड तैयारी"),
        "Permissions" to ("అనుమతులు" to "अनुमतियाँ"),
        "Language" to ("భాష" to "भाषा"),
        "I am a…" to ("నేను…" to "मैं हूँ…"),
        "Bunk buddy" to ("బంక్ బడ్డీ" to "बंक बडी"),
        "Class updates" to ("క్లాస్ అప్‌డేట్స్" to "क्लास अपडेट"),
        "Bunk planner & attendance calculator" to ("బంక్ ప్లానర్ & అటెండెన్స్ కాలిక్యులేటర్" to "बंक प्लानर और अटेंडेंस कैलकुलेटर"),
        // switches
        "Class-ending nudge" to ("క్లాస్ ముగిసే రిమైండర్" to "क्लास खत्म होने की याद"),
        "Morning summary" to ("ఉదయం సారాంశం" to "सुबह का सारांश"),
        "Weekend prep reminders" to ("వీకెండ్ రిమైండర్లు" to "वीकेंड रिमाइंडर"),
        "Check for updates" to ("అప్‌డేట్స్ చెక్ చేయి" to "अपडेट जाँचें"),
        "Beta updates" to ("బీటా అప్‌డేట్స్" to "बीटा अपडेट"),
        "Vibrate during class" to ("క్లాస్ సమయంలో వైబ్రేట్" to "क्लास के दौरान वाइब्रेट"),
        "Next class on lock screen" to ("లాక్ స్క్రీన్‌పై తర్వాతి క్లాస్" to "लॉक स्क्रीन पर अगली क्लास"),
        // stats
        "Overall attendance" to ("మొత్తం హాజరు" to "कुल उपस्थिति"),
        "Classes taken" to ("తీసుకున్న క్లాసులు" to "ली गई क्लासें"),
        "Day streak" to ("రోజుల స్ట్రీక్" to "दिन की स्ट्रीक"),
        "Classes / week" to ("క్లాసులు / వారం" to "क्लासें / हफ़्ता"),
        "Hours / week" to ("గంటలు / వారం" to "घंटे / हफ़्ता"),
        "Busiest day" to ("బిజీ రోజు" to "सबसे व्यस्त दिन"),
        "Attendance by subject" to ("సబ్జెక్ట్ వారీగా హాజరు" to "विषय के अनुसार उपस्थिति"),
        "Classes taken by subject" to ("సబ్జెక్ట్ వారీగా తీసుకున్న క్లాసులు" to "विषय के अनुसार ली गई क्लासें"),
        // exams / common
        "Upcoming exams" to ("రాబోయే పరీక్షలు" to "आने वाली परीक्षाएँ"),
        "Past exams" to ("అయిపోయిన పరీక్షలు" to "पुरानी परीक्षाएँ"),
        "Upload exam timetable" to ("పరీక్షల టైమ్‌టేబుల్ అప్‌లోడ్ చేయి" to "परीक्षा टाइमटेबल अपलोड करें"),
        "Save" to ("సేవ్" to "सेव"),
        "Cancel" to ("రద్దు" to "रद्द करें"),
        "Delete" to ("తొలగించు" to "हटाएँ"),
        "Edit" to ("మార్చు" to "बदलें"),
        "Share" to ("షేర్" to "शेयर"),
        "Yes" to ("అవును" to "हाँ"),
        "No" to ("కాదు" to "नहीं"),
        "Student" to ("విద్యార్థి" to "छात्र"),
        "Teacher" to ("టీచర్" to "शिक्षक"),
    )

    private val EMOJI_PREFIX = Regex("""^([^\p{L}\p{N}"']+)(.*)$""")

    fun tr(text: String, lang: String): String {
        if (lang == "en" || text.isBlank()) return text
        T[text]?.let { return if (lang == "te") it.first else it.second }
        // "🎨 Appearance" → keep the emoji, translate the words.
        val m = EMOJI_PREFIX.matchEntire(text) ?: return text
        val rest = m.groupValues[2]
        val t = T[rest] ?: return text
        return m.groupValues[1] + if (lang == "te") t.first else t.second
    }
}

/** Translate a UI string for the current app language. */
@Composable
@ReadOnlyComposable
fun tr(text: String): String = Strings.tr(text, LocalLanguage.current)
