package com.dastan.dentalclinicmanager

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

enum class AppLanguage { ENGLISH, KURDISH, ARABIC }

internal val LocalAppLanguage = compositionLocalOf { AppLanguage.ENGLISH }

internal object CurrentAppLanguage {
    @Volatile
    var current: AppLanguage = AppLanguage.ENGLISH

    fun load(context: Context): AppLanguage {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val raw = prefs.getString("app_language", AppLanguage.ENGLISH.name) ?: AppLanguage.ENGLISH.name
        val loaded = runCatching { AppLanguage.valueOf(raw) }.getOrDefault(AppLanguage.ENGLISH)
        current = loaded
        return loaded
    }

    fun save(context: Context, language: AppLanguage) {
        current = language
        context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit().putString("app_language", language.name).apply()
    }
}

@Composable
internal fun L(english: String): String = trText(LocalAppLanguage.current, english)

internal fun lStr(english: String, language: AppLanguage = CurrentAppLanguage.current): String =
    trText(language, english)

private val KURDISH_PHRASES: Map<String, String> = mapOf(
    // App & Navigation
    "Dental Clinic Manager" to "بەڕێوەبردنی کلینیکی ددان",
    "DentalClinics" to "کلینیکەکانی ددان",
    "Home" to "سەرەکی",
    "Dashboard" to "پەڕەی سەرەکی",
    "Patients" to "نەخۆشەکان",
    "Appointments" to "کاتەکان",
    "Payments" to "پارەدانەکان",
    "Invoices" to "پسوولەکان",
    "Invoice" to "پسوولە",
    "Treatment plans" to "پلانی چارەسەر",
    "More" to "زیاتر",
    "Language" to "زمان",
    "Clinic tools and management" to "ئامراز و بەڕێوەبردنی کلینیک",

    // Auth / Login Screen
    "Owner, Manager & Dentist Sign-In" to "چوونەژوورەوەی خاوەن، بەڕێوەبەر و پزیشکی ددان",
    "Email address" to "ناونیشانی ئیمەیڵ",
    "Password" to "وشەی نهێنی",
    "Show" to "نیشاندان",
    "Hide" to "شاردنەوە",
    "Sign in securely" to "چوونەژوورەوەی پارێزراو",
    "Enter your email and password." to "ئیمەیڵ و وشەی نهێنیەکەت بنووسە.",
    "Offline-ready clinic workspace synced with your DentalClinics web portal. Public registration is disabled." to "شوێنی کاری کلینیک ئامادەیە بۆ کارکردن بەبێ ئینتەرنێت و هاوکاتکردن لەگەڵ پۆرتاڵی وێب. تۆمارکردنی گشتی داخراوە.",
    "Offline mode · Using verified encrypted session" to "دۆخی بێ ئینتەرنێت · دانیشتنی کۆدکراو بەکاردێت",
    "Read-only plan: renew subscription to sync new changes." to "پلانی تەنیا خوێندنەوە: بۆ هاوکاتکردنی گۆڕانکارییە نوێیەکان بەشداربوون نوێ بکەوە.",
    "Your session expired. Please sign in again." to "دانیشتنەکەت بەسەرچوو. تکایە دووبارە بچۆ ژوورەوە.",
    "Sign-in failed. Check your connection and credentials." to "چوونەژوورەوە سەرکەوتوو نەبوو. پەیوەندی و زانیارییەکانت بپشکنە.",
    "Your account is not yet assigned to an active clinic. Ask your clinic Manager for approval." to "هەژمارەکەت هێشتا بە هیچ کلینیکێکی چالاکەوە نەبەستراوەتەوە. داوای پەسەندکردن لە بەڕێوەبەر بکە.",

    // Dashboard
    "Welcome back" to "بەخێربێیتەوە",
    "Your clinic at a glance" to "کلینیکەکەت بە یەک نیگا",
    "Keep patient care and today's schedule organised." to "چاودێری نەخۆش و خشتەی ئەمڕۆت ڕێکبخە.",
    "CLINIC OVERVIEW" to "پوختەی کلینیک",
    "Quick actions" to "کردارە خێراکان",
    "＋  Patient" to "＋  نەخۆش",
    "＋  Appointment" to "＋  کاتی نوێ",
    "Clinic workspace" to "شوێنی کاری کلینیک",
    "👥   View patients" to "👥   بینینی نەخۆشەکان",
    "▦   View appointments" to "▦   بینینی کاتەکان",
    "Today's appointments" to "کاتەکانی ئەمڕۆ",
    "Total patients" to "کۆی نەخۆشەکان",

    // More Menu
    "Payments · read only" to "پارەدانەکان · تەنیا خوێندنەوە",
    "Service price list" to "لیستی نرخی خزمەتگوزارییەکان",
    "Calculator" to "ژمێرەر",
    "Currency converter" to "گۆڕینەوەی دراو",
    "Clinic accounts & profiles" to "هەژمار و پڕۆفایلی کلینیک",
    "Patient Media Export" to "هەناردەکردنی وێنە و ڤیدیۆی نەخۆش",

    // Common Buttons & Labels
    "Save" to "پاشەکەوتکردن",
    "Save changes" to "پاشەکەوتکردنی گۆڕانکارییەکان",
    "Cancel" to "پاشگەزبوونەوە",
    "Delete" to "سڕینەوە",
    "Edit" to "دەستکاری",
    "Archive" to "ئەرشیفکردن",
    "Close" to "داخستن",
    "OK" to "باشە",
    "Add" to "زیادکردن",
    "Remove" to "لابردن",
    "Stay" to "مانەوە",
    "Exit" to "دەرچوون",
    "Yes" to "بەڵێ",
    "No" to "نەخێر",
    "All" to "هەموو",
    "Sort" to "ڕیزکردن",
    "From" to "لە",
    "To" to "بۆ",
    "Clear date filter" to "سڕینەوەی فلتەری بەروار",
    "Today" to "ئەمڕۆ",
    "Error" to "هەڵە",
    "Notes" to "تێبینی",
    "Status" to "دۆخ",
    "Phone" to "ژمارەی مۆبایل",
    "Phone number" to "ژمارەی مۆبایل",
    "Primary phone" to "ژمارەی سەرەکی",
    "Secondary phone" to "ژمارەی دووەم",
    "Primary contact number" to "ژمارەی پەیوەندی سەرەکی",
    "Secondary contact number" to "ژمارەی پەیوەندی دووەم",
    "Date of birth" to "بەرواری لەدایکبوون",
    "Medical history" to "مێژووی پزیشکی",
    "Patient" to "نەخۆش",
    "Select patient" to "هەڵبژاردنی نەخۆش",
    "Change patient" to "گۆڕینی نەخۆش",
    "Search patients" to "گەڕان بەدوای نەخۆش",
    "Search name, patient code or treatment" to "گەڕان بە ناو، کۆدی نەخۆش یان چارەسەر",
    "No patients registered yet." to "هێشتا هیچ نەخۆشێک تۆمار نەکراوە.",
    "No matching patient found." to "هیچ نەخۆشێکی هاوتا نەدۆزرایەوە.",
    "Cannot read selected file" to "نەتوانرا فایلی هەڵبژێردراو بخوێندرێتەوە",
    "Patient could not be saved" to "نەتوانرا نەخۆش پاشەکەوت بکرێت",
    "Export failed" to "هەناردەکردن سەرکەوتوو نەبوو",

    // Exit Dialog
    "Exit Dental Clinic Manager?" to "دەتەوێت لە بەرنامە دەربچیت؟",
    "Are you sure you want to close the app?" to "دڵنیایت دەتەوێت بەرنامەکە دابخەیت؟",

    // Patient List, Sorting & Import
    "📂  Import Patient Data (JSON)" to "📂  هاوردەکردنی داتای نەخۆش (JSON)",
    "Patient import" to "هاوردەکردنی نەخۆش",
    "Preview patient import" to "پێشبینینی هاوردەکردنی نەخۆش",
    "Existing patient codes will be skipped. Existing records will not be overwritten." to "کۆدی نەخۆشە هەبووەکان تێپەڕێنرێن و داتای پێشوو ناگۆڕدرێت.",
    "Import new patients" to "هاوردەکردنی نەخۆشە نوێیەکان",
    "A to Z" to "ئەلف تا ی (A–Z)",
    "Z to A" to "ی تا ئەلف (Z–A)",
    "Code Ascending" to "کۆد لە کەم بۆ زۆر",
    "Code Descending" to "کۆد لە زۆر بۆ کەم",
    "Date Modified" to "کاتی گۆڕانکاری",
    "Register patient" to "تۆمارکردنی نەخۆش",
    "＋ Register new patient" to "＋ تۆمارکردنی نەخۆشی نوێ",
    "Continue registration" to "بەردەوامبوون لە تۆمارکردن",

    // Categories
    "General Dentistry" to "پزیشکی گشتی ددان",
    "Orthodontics" to "ڕاستکردنەوەی ددان",
    "Implants" to "چاندنەوەی ددان",
    "Endodontics" to "چارەسەری ڕەگی ددان",
    "Restorative" to "پڕکردنەوە و نۆژەنکردنەوە",
    "Crowns & Bridges" to "تاج و پرد",
    "Periodontal" to "چارەسەری پووک",
    "Pediatric" to "پزیشکی ددانی منداڵان",
    "Cosmetic" to "جوانکاری ددان",

    // Patient Registration / Edit Dialogs
    "First name *" to "ناوی یەکەم *",
    "Middle name" to "ناوی باوک",
    "Middle name *" to "ناوی باوک *",
    "Last name *" to "ناوی باپیر / خێزان *",
    "Gender *" to "ڕەگەز *",
    "Male" to "نێر",
    "Female" to "مێ",
    "Age" to "تەمەن",
    "Or enter birthday (YYYY-MM-DD)" to "یان بەرواری لەدایکبوون بنووسە (YYYY-MM-DD)",
    "Age will be calculated automatically" to "تەمەن بە شێوەی خۆکار هەژمار دەکرێت",
    "Patient WhatsApp language *" to "زمانی واتساپی نەخۆش *",
    "Kurdish" to "کوردی",
    "English" to "ئینگلیزی",
    "Arabic" to "عەرەبی",
    "Treatment categories" to "جۆری چارەسەرەکان",
    "Treatment categories (select all that apply)" to "جۆری چارەسەرەکان (هەمووی هەڵبژێرە کە گونجاوە)",
    "Custom category" to "جۆری تایبەت",

    // Media Export
    "Package all photos and videos attached to patient profiles into one ZIP, separated into folders by patient code." to "هەموو وێنە و ڤیدیۆی نەخۆشەکان لە یەک فایلی ZIPدا کۆبکەرەوە، بە فۆڵدەری جیا بۆ هەر کۆدێکی نەخۆش.",
    "Photos" to "وێنەکان",
    "Videos" to "ڤیدیۆکان",
    "No patient photos or videos are currently attached to patient profiles." to "لە ئێستادا هیچ وێنە یان ڤیدیۆیەک بۆ نەخۆشەکان هاوپێچ نەکراوە.",
    "Included patient folders" to "فۆڵدەرە هاوپێچکراوەکانی نەخۆش",
    "Export All Patient Media (.ZIP)" to "هەناردەکردنی هەموو میدیای نەخۆش (.ZIP)",
    "Open Exported Media Archive" to "کردنەوەی فایلی ZIPی هەناردەکراو",
    "Original attachments remain untouched. Files the app cannot read are skipped and counted." to "فایلە سەرەکییەکان دەستکاری ناکرێن. ئەو فایلانەی ناخوێندرێنەوە تێپەڕێنرێن.",

    // Service Price List
    "Prices are selectable while creating an invoice. Existing invoice prices remain unchanged." to "نرخەکان لە کاتی دروستکردنی پسوولە هەڵدەبژێردرێن. پسوولەکانی پێشوو ناگۆڕدرێن.",
    "＋ Add service" to "＋ زیادکردنی خزمەتگوزاری",
    "No active services yet. Add your first service." to "هێشتا هیچ خزمەتگوزارییەکی چالاک نییە. یەکەم خزمەتگوزاریت زیاد بکە.",
    "Add service" to "زیادکردنی خزمەتگوزاری",
    "Edit service" to "دەستکاری خزمەتگوزاری",
    "Service name" to "ناوی خزمەتگوزاری",
    "Standard price" to "نرخی ستاندارد",
    "IQD · Iraqi Dinar (د.ع)" to "IQD · دیناری عێراقی (د.ع)",
    "USD · US Dollar ($)" to "USD · دۆلاری ئەمریکی ($)",
    "Currency (IQD / USD)" to "دراو (IQD / USD)",

    // Calculator & Currency Converter
    "AC" to "پاک",
    "USD → IQD" to "دۆلار ← دینار",
    "IQD → USD" to "دینار ← دۆلار",
    "Set the market rate in the third tab. Conversions use that rate." to "نرخی بازاڕ لە بەشی سێیەم دیاری بکە. گۆڕینەوەکان بەو نرخە ئەنجام دەدرێن.",
    "Amount in USD" to "بڕ بە دۆلار (USD)",
    "Amount in IQD" to "بڕ بە دینار (IQD)",
    "IQD result: " to "ئەنجام بە دینار: ",
    "USD result: " to "ئەنجام بە دۆلار: ",
    "Based on 100 USD = " to "بەپێی ١٠٠ دۆلار = ",
    "100 USD equals how many IQD?" to "١٠٠ دۆلار یەکسانە بە چەند دینار؟",
    "Current rate: 100 USD = " to "نرخی ئێستا: ١٠٠ دۆلار = ",

    // Odontogram
    "← Patient" to "→ نەخۆش",
    "Select a tooth, surface and condition, then save the finding." to "ددان و ڕوو و بارودۆخ هەڵبژێرە، پاشان پاشەکەوتی بکە.",
    "Permanent teeth" to "ددانە هەمیشەییەکان",
    "Primary teeth" to "ددانە شیرییەکان",
    "Surface" to "ڕوو",
    "Whole tooth" to "هەموو ددانەکە",
    "Condition" to "دۆخ",
    "Healthy" to "تەندروست",
    "Caries" to "کلۆربوون",
    "Restoration" to "پڕکردنەوە",
    "Missing" to "نەماوە",
    "Crown" to "تاج",
    "Root canal" to "ڕەگی ددان",
    "Planned treatment" to "چارەسەری پلاندانراو",
    "Completed treatment" to "چارەسەری تەواوکراو",
    "Save tooth finding" to "پاشەکەوتکردنی دۆزینەوەی ددان",
    "No findings saved yet." to "هێشتا هیچ تۆمارێک پاشەکەوت نەکراوە.",
    "Clinical documentation aid only. Confirm findings clinically before treatment." to "تەنیا بۆ تۆمارکردنی کلینیکییە. پێش چارەسەر بە شێوەی کلینیکی دڵنیا ببەوە.",

    // Appointments & Calendar
    "Manage your daily schedule" to "خشتەی ڕۆژانەت بەڕێوەببە",
    "＋  New appointment" to "＋  کاتی نوێ",
    "New appointment" to "کاتی نوێ",
    "List view" to "لیست",
    "Grid view" to "خشتە",
    "Calendar view" to "ڕۆژژمێر",
    "▦  Choose date" to "▦  هەڵبژاردنی بەروار",
    "Show appointments" to "نیشاندانی کاتەکان",
    "No appointments yet." to "هێشتا هیچ کاتێک نییە.",
    "Delete appointment?" to "سڕینەوەی ئەم کاتە؟",
    "This appointment will be removed. Continue?" to "ئەم کاتە لادەبرێت. بەردەوام بیت؟",
    "Type name, patient code or phone" to "ناو، کۆدی نەخۆش یان ژمارە بنووسە",
    "Treatment performed today" to "ئەو چارەسەرەی ئەمڕۆ کراوە",
    "Plan for next appointment" to "پلانی سەردانی داهاتوو",
    "Mark completed" to "وەک تەواوکراو",
    "Scheduled" to "دیاریکراو",
    "Completed" to "تەواوکراو",
    "Cancelled" to "هەڵوەشێنراوە",
    "No-show" to "نەهات",
    "Planned" to "پلاندانراو",
    "Sun" to "یەکشەممە",
    "Mon" to "دووشەممە",
    "Tue" to "سێشەممە",
    "Wed" to "چوارشەممە",
    "Thu" to "پێنجشەممە",
    "Fri" to "هەینی",
    "Sat" to "شەممە",

    // Follow-up & Messaging
    "✉ Message" to "✉ نامە",
    "Mark replied" to "وەک وەڵامدراوە",
    "WhatsApp me" to "واتساپ بۆ من",
    "Choose messaging app" to "بەرنامەی نامەناردن هەڵبژێرە",
    "WhatsApp" to "واتساپ",
    "Viber" to "ڤایبەر",
    "Not registered" to "تۆمار نەکراوە",
    "Custom message" to "نامەی تایبەت",
    "Remind me after (hours)" to "بیرخستنەوە دوای (کاتژمێر)",
    "Your WhatsApp number (with country code)" to "ژمارەی واتساپی خۆت (لەگەڵ کۆدی وڵات)",
    "After sending, return here and tap “I sent it” to start the no-reply timer." to "دوای ناردن، بگەڕێوە ئێرە و کلیک لە «ناردم» بکە بۆ دەستپێکردنی بیرخستنەوە.",
    "I sent it · Start follow-up" to "ناردم · دەستپێکردنی بەدواداچوون",
    "Could not open WhatsApp. Check the phone number and app installation." to "نەتوانرا واتساپ بکرێتەوە. ژمارە و بەرنامەکە بپشکنە.",
    "Patient phone number is missing or invalid." to "ژمارەی نەخۆش بوونی نییە یان هەڵەیە.",
    "Viber is not available. Install Viber or check the phone number." to "ڤایبەر بەردەست نییە. دایمەزرێنە یان ژمارەکە بپشکنە.",
    "Viber could not open this number. Check that Viber is installed." to "نەتوانرا ئەم ژمارەیە لە ڤایبەر بکرێتەوە.",

    // Invoices & Payments
    "Payment history · read only" to "مێژووی پارەدان · تەنیا خوێندنەوە",
    "No payments recorded yet." to "هێشتا هیچ پارەدانێک تۆمار نەکراوە.",
    "No invoices yet" to "هێشتا هیچ پسوولەیەک نییە",
    "PAID" to "دراوە",
    "UNPAID" to "نەدراوە",
    "Record payment / issue receipt" to "تۆمارکردنی پارەدان / پسوولە",
    "Create multi-service invoice" to "دروستکردنی پسوولەی فرە-خزمەتگوزاری",
    "Service line items" to "لیستی خزمەتگوزارییەکان",
    "Choose from price list" to "لە لیستی نرخ هەڵبژێرە",
    "Service / treatment" to "خزمەتگوزاری / چارەسەر",
    "Service date" to "بەرواری خزمەتگوزاری",
    "Tooth reference (optional)" to "ئاماژەی ددان (ئارەزوومەندانە)",
    "Status (e.g. Planned / Completed)" to "دۆخ (بۆ نموونە پلاندانراو / تەواوکراو)",
    "Price" to "نرخ",
    "Discount" to "داشکاندن",
    "PERCENT" to "ڕێژە (%)",
    "FIXED" to "بڕی دیاریکراو",
    "Fixed amount" to "بڕی دیاریکراو",
    "No discount" to "بێ داشکاندن",
    "Discount value" to "بڕی داشکاندن",
    "＋ Add another service" to "＋ زیادکردنی خزمەتگوزاری دیکە",
    "Invoice discount (%) applied separately per currency" to "داشکاندنی پسوولە (%) بە جیا بۆ هەر دراوێک دادەنرێت",
    "Preview (separate currencies)" to "پێشبینین (بەپێی دراو)",
    "Invoice date" to "بەرواری پسوولە",
    "Invoice notes" to "تێبینی پسوولە",
    "Add a patient before creating an invoice." to "پێش دروستکردنی پسوولە نەخۆشێک زیاد بکە.",
    "Complete each service name, positive price and currency before saving." to "پێش پاشەکەوتکردن ناو، نرخ و دراوی هەموو خزمەتگوزارییەکان تەواو بکە.",
    "Save invoice" to "پاشەکەوتکردنی پسوولە",
    "Choose the currency being paid:" to "ئەو دراوە هەڵبژێرە کە پارەکە پێی دەدرێت:",
    "Payment amount" to "بڕی پارەدان",
    "Payment date" to "بەرواری پارەدان",
    "Payment note / method" to "تێبینی / شێوازی پارەدان",
    "Save installment / receipt" to "پاشەکەوتکردنی قیست / پسوولە",
    "Add payment" to "زیادکردنی پارەدان",
    "Add treatment plan" to "زیادکردنی پلانی چارەسەر",
    "No treatment plans yet." to "هێشتا هیچ پلانی چارەسەر نییە.",
    "Zain Iraq" to "زەین عێراق",

    // Clinic Accounts & Setup
    "Welcome to DentalClinics" to "بەخێربێیت بۆ DentalClinics",
    "Set up your clinic. The first account becomes its Manager." to "کلینیکەکەت ڕێکبخە. یەکەم هەژمار دەبێتە بەڕێوەبەر.",
    "Clinic name" to "ناوی کلینیک",
    "Manager profile" to "پڕۆفایلی بەڕێوەبەر",
    "Full name" to "ناوی تەواو",
    "Professional title / specialty" to "پسپۆڕی / ناونیشان",
    "This first setup stores a local profile only. Secure sign-in and multi-device cloud accounts will be connected in the authentication milestone." to "ئەم ڕێکخستنە تەنیا لەسەر ئامێرەکە پاشەکەوت دەکرێت. هەژماری هەور لە قۆناغی دواتر دەبەسترێتەوە.",
    "Clinic name, full name and email are required." to "ناوی کلینیک، ناوی تەواو و ئیمەیڵ پێویستن.",
    "Create clinic and Manager" to "دروستکردنی کلینیک و بەڕێوەبەر",
    "Clinic accounts" to "هەژمارەکانی کلینیک",
    "The Manager has full clinic access. Dentist accounts are individual profiles; secure authentication and server-side permissions are part of the cloud milestone." to "بەڕێوەبەر دەسەڵاتی تەواوی هەیە. هەژماری پزیشکەکان بە جیا بەڕێوەدەبرێن.",
    "Manager" to "بەڕێوەبەر",
    "Dentist" to "پزیشکی ددان",
    "Active profile" to "پڕۆفایلی چالاک",
    "Inactive profile" to "پڕۆفایلی ناچالاک",
    "Deactivate profile" to "ناچالاککردن",
    "Activate profile" to "چالاککردن",
    "Add dentist account" to "زیادکردنی هەژماری پزیشکی ددان",
    "New dentist profile" to "پڕۆفایلی نوێی پزیشک",
    "Email" to "ئیمەیڵ",
    "Specialty" to "پسپۆڕی",
    "Save profile" to "پاشەکەوتکردنی پڕۆفایل"
)

private val ARABIC_PHRASES: Map<String, String> = mapOf(
    // App & Navigation
    "Dental Clinic Manager" to "إدارة عيادة الأسنان",
    "DentalClinics" to "عيادات الأسنان",
    "Home" to "الرئيسية",
    "Dashboard" to "لوحة التحكم",
    "Patients" to "المرضى",
    "Appointments" to "المواعيد",
    "Payments" to "المدفوعات",
    "Invoices" to "الفواتير",
    "Invoice" to "فاتورة",
    "Treatment plans" to "خطط العلاج",
    "More" to "المزيد",
    "Language" to "اللغة",
    "Clinic tools and management" to "أدوات وإدارة العيادة",

    // Auth / Login Screen
    "Owner, Manager & Dentist Sign-In" to "تسجيل دخول المالك والمدير والطبيب",
    "Email address" to "البريد الإلكتروني",
    "Password" to "كلمة المرور",
    "Show" to "إظهار",
    "Hide" to "إخفاء",
    "Sign in securely" to "تسجيل دخول آمن",
    "Enter your email and password." to "أدخل البريد الإلكتروني وكلمة المرور.",
    "Offline-ready clinic workspace synced with your DentalClinics web portal. Public registration is disabled." to "مساحة عمل جاهزة بدون إنترنت ومتزامنة مع بوابة الويب. التسجيل العام معطّل.",
    "Offline mode · Using verified encrypted session" to "وضع عدم الاتصال · استخدام الجلسة المشفرة",
    "Read-only plan: renew subscription to sync new changes." to "وضع القراءة فقط: جدّد الاشتراك لمزامنة التغييرات.",
    "Your session expired. Please sign in again." to "انتهت جلستك. يرجى تسجيل الدخول مجدداً.",
    "Sign-in failed. Check your connection and credentials." to "فشل تسجيل الدخول. تحقق من الاتصال والبيانات.",
    "Your account is not yet assigned to an active clinic. Ask your clinic Manager for approval." to "حسابك غير مرتبط بعيادة نشطة بعد. اطلب الموافقة من مدير العيادة.",

    // Dashboard
    "Welcome back" to "أهلاً بعودتك",
    "Your clinic at a glance" to "ملخص عيادتك",
    "Keep patient care and today's schedule organised." to "نظّم رعاية المرضى وجدول اليوم بسهولة.",
    "CLINIC OVERVIEW" to "نظرة عامة على العيادة",
    "Quick actions" to "إجراءات سريعة",
    "＋  Patient" to "＋  مريض",
    "＋  Appointment" to "＋  موعد جديد",
    "Clinic workspace" to "مساحة عمل العيادة",
    "👥   View patients" to "👥   عرض المرضى",
    "▦   View appointments" to "▦   عرض المواعيد",
    "Today's appointments" to "مواعيد اليوم",
    "Total patients" to "إجمالي المرضى",

    // More Menu
    "Payments · read only" to "المدفوعات · للقراءة فقط",
    "Service price list" to "قائمة أسعار الخدمات",
    "Calculator" to "الحاسبة",
    "Currency converter" to "محوّل العملات",
    "Clinic accounts & profiles" to "حسابات وملفات العيادة",
    "Patient Media Export" to "تصدير وسائط المرضى",

    // Common Buttons & Labels
    "Save" to "حفظ",
    "Save changes" to "حفظ التغييرات",
    "Cancel" to "إلغاء",
    "Delete" to "حذف",
    "Edit" to "تعديل",
    "Archive" to "أرشفة",
    "Close" to "إغلاق",
    "OK" to "موافق",
    "Add" to "إضافة",
    "Remove" to "إزالة",
    "Stay" to "البقاء",
    "Exit" to "خروج",
    "Yes" to "نعم",
    "No" to "لا",
    "All" to "الكل",
    "Sort" to "ترتيب",
    "From" to "من",
    "To" to "إلى",
    "Clear date filter" to "مسح فلتر التاريخ",
    "Today" to "اليوم",
    "Error" to "خطأ",
    "Notes" to "ملاحظات",
    "Status" to "الحالة",
    "Phone" to "الهاتف",
    "Phone number" to "رقم الهاتف",
    "Primary phone" to "الهاتف الأساسي",
    "Secondary phone" to "الهاتف الثانوي",
    "Primary contact number" to "رقم التواصل الأساسي",
    "Secondary contact number" to "رقم التواصل الثانوي",
    "Date of birth" to "تاريخ الميلاد",
    "Medical history" to "التاريخ الطبي",
    "Patient" to "المريض",
    "Select patient" to "اختر المريض",
    "Change patient" to "تغيير المريض",
    "Search patients" to "البحث عن مريض",
    "Search name, patient code or treatment" to "ابحث بالاسم أو رقم المريض أو العلاج",
    "No patients registered yet." to "لا يوجد مرضى مسجلون بعد.",
    "No matching patient found." to "لم يتم العثور على مريض مطابق.",
    "Cannot read selected file" to "لا يمكن قراءة الملف المحدد",
    "Patient could not be saved" to "تعذّر حفظ بيانات المريض",
    "Export failed" to "فشل التصدير",

    // Exit Dialog
    "Exit Dental Clinic Manager?" to "هل تريد الخروج من التطبيق؟",
    "Are you sure you want to close the app?" to "هل أنت متأكد من إغلاق التطبيق؟",

    // Patient List, Sorting & Import
    "📂  Import Patient Data (JSON)" to "📂  استيراد بيانات المرضى (JSON)",
    "Patient import" to "استيراد المرضى",
    "Preview patient import" to "معاينة استيراد المرضى",
    "Existing patient codes will be skipped. Existing records will not be overwritten." to "سيتم تخطي أرقام المرضى الموجودة دون استبدال السجلات الحالية.",
    "Import new patients" to "استيراد المرضى الجدد",
    "A to Z" to "أ إلى ي (A–Z)",
    "Z to A" to "ي إلى أ (Z–A)",
    "Code Ascending" to "الرمز تصاعدياً",
    "Code Descending" to "الرمز تنازلياً",
    "Date Modified" to "تاريخ التعديل",
    "Register patient" to "تسجيل مريض",
    "＋ Register new patient" to "＋ تسجيل مريض جديد",
    "Continue registration" to "متابعة التسجيل",

    // Categories
    "General Dentistry" to "طب الأسنان العام",
    "Orthodontics" to "تقويم الأسنان",
    "Implants" to "زراعة الأسنان",
    "Endodontics" to "علاج العصب",
    "Restorative" to "الحشوات والترميم",
    "Crowns & Bridges" to "التيجان والجسور",
    "Periodontal" to "علاج اللثة",
    "Pediatric" to "طب أسنان الأطفال",
    "Cosmetic" to "تجميل الأسنان",

    // Registration / Edit Dialogs
    "First name *" to "الاسم الأول *",
    "Middle name" to "الاسم الأوسط",
    "Middle name *" to "الاسم الأوسط *",
    "Last name *" to "اسم العائلة *",
    "Gender *" to "الجنس *",
    "Male" to "ذكر",
    "Female" to "أنثى",
    "Age" to "العمر",
    "Or enter birthday (YYYY-MM-DD)" to "أو أدخل تاريخ الميلاد (YYYY-MM-DD)",
    "Age will be calculated automatically" to "سيتم حساب العمر تلقائياً",
    "Patient WhatsApp language *" to "لغة واتساب المريض *",
    "Kurdish" to "كردي",
    "English" to "إنجليزي",
    "Arabic" to "عربي",
    "Treatment categories" to "فئات العلاج",
    "Treatment categories (select all that apply)" to "فئات العلاج (اختر كل ما ينطبق)",
    "Custom category" to "فئة مخصصة",

    // Media Export
    "Package all photos and videos attached to patient profiles into one ZIP, separated into folders by patient code." to "جمع جميع صور وفيديوهات المرضى في ملف ZIP واحد داخل مجلدات حسب رمز المريض.",
    "Photos" to "الصور",
    "Videos" to "الفيديوهات",
    "No patient photos or videos are currently attached to patient profiles." to "لا توجد صور أو فيديوهات مرفقة حالياً.",
    "Included patient folders" to "مجلدات المرضى المضمنة",
    "Export All Patient Media (.ZIP)" to "تصدير جميع وسائط المرضى (.ZIP)",
    "Open Exported Media Archive" to "فتح ملف الوسائط المصدّر",
    "Original attachments remain untouched. Files the app cannot read are skipped and counted." to "تبقى المرفقات الأصلية كما هي. يتم تخطي الملفات غير المقروءة.",

    // Service Price List
    "Prices are selectable while creating an invoice. Existing invoice prices remain unchanged." to "يمكن اختيار الأسعار أثناء إنشاء الفاتورة. الفواتير السابقة لا تتغير.",
    "＋ Add service" to "＋ إضافة خدمة",
    "No active services yet. Add your first service." to "لا توجد خدمات نشطة بعد. أضف أول خدمة.",
    "Add service" to "إضافة خدمة",
    "Edit service" to "تعديل الخدمة",
    "Service name" to "اسم الخدمة",
    "Standard price" to "السعر القياسي",
    "IQD · Iraqi Dinar (د.ع)" to "IQD · دينار عراقي (د.ع)",
    "USD · US Dollar ($)" to "USD · دولار أمريكي ($)",
    "Currency (IQD / USD)" to "العملة (IQD / USD)",

    // Calculator & Currency Converter
    "AC" to "مسح",
    "USD → IQD" to "دولار ← دينار",
    "IQD → USD" to "دينار ← دولار",
    "Set the market rate in the third tab. Conversions use that rate." to "حدّد سعر السوق في التبويب الثالث ليتم التحويل بناءً عليه.",
    "Amount in USD" to "المبلغ بالدولار (USD)",
    "Amount in IQD" to "المبلغ بالدينار (IQD)",
    "IQD result: " to "النتيجة بالدينار: ",
    "USD result: " to "النتيجة بالدولار: ",
    "Based on 100 USD = " to "اعتماداً على 100 دولار = ",
    "100 USD equals how many IQD?" to "كم دينار يعادل 100 دولار؟",
    "Current rate: 100 USD = " to "السعر الحالي: 100 دولار = ",

    // Odontogram
    "← Patient" to "→ المريض",
    "Select a tooth, surface and condition, then save the finding." to "اختر السن والسطح والحالة ثم احفظ النتيجة.",
    "Permanent teeth" to "الأسنان الدائمة",
    "Primary teeth" to "الأسنان اللبنية",
    "Surface" to "السطح",
    "Whole tooth" to "السن بالكامل",
    "Condition" to "الحالة",
    "Healthy" to "سليم",
    "Caries" to "تسوس",
    "Restoration" to "حشوة",
    "Missing" to "مفقود",
    "Crown" to "تاج",
    "Root canal" to "علاج عصب",
    "Planned treatment" to "علاج مخطط",
    "Completed treatment" to "علاج مكتمل",
    "Save tooth finding" to "حفظ حالة السن",
    "No findings saved yet." to "لا توجد نتائج محفوظة بعد.",
    "Clinical documentation aid only. Confirm findings clinically before treatment." to "أداة توثيق مساعدة فقط. تأكد من التشخيص سريرياً قبل العلاج.",

    // Appointments & Calendar
    "Manage your daily schedule" to "إدارة جدولك اليومي",
    "＋  New appointment" to "＋  موعد جديد",
    "New appointment" to "موعد جديد",
    "List view" to "عرض القائمة",
    "Grid view" to "عرض الشبكة",
    "Calendar view" to "عرض التقويم",
    "▦  Choose date" to "▦  اختر التاريخ",
    "Show appointments" to "عرض المواعيد",
    "No appointments yet." to "لا توجد مواعيد بعد.",
    "Delete appointment?" to "حذف الموعد؟",
    "This appointment will be removed. Continue?" to "سيتم حذف هذا الموعد. هل تريد المتابعة؟",
    "Type name, patient code or phone" to "اكتب الاسم أو رمز المريض أو الهاتف",
    "Treatment performed today" to "العلاج المنجز اليوم",
    "Plan for next appointment" to "خطة الموعد القادم",
    "Mark completed" to "تحديد كمكتمل",
    "Scheduled" to "محدد",
    "Completed" to "مكتمل",
    "Cancelled" to "ملغى",
    "No-show" to "لم يحضر",
    "Planned" to "مخطط",
    "Sun" to "الأحد",
    "Mon" to "الإثنين",
    "Tue" to "الثلاثاء",
    "Wed" to "الأربعاء",
    "Thu" to "الخميس",
    "Fri" to "الجمعة",
    "Sat" to "السبت",

    // Follow-up & Messaging
    "✉ Message" to "✉ رسالة",
    "Mark replied" to "تحديد كمُجاب",
    "WhatsApp me" to "واتساب لي",
    "Choose messaging app" to "اختر تطبيق المراسلة",
    "WhatsApp" to "واتساب",
    "Viber" to "فايبر",
    "Not registered" to "غير مسجّل",
    "Custom message" to "رسالة مخصصة",
    "Remind me after (hours)" to "ذكّرني بعد (ساعات)",
    "Your WhatsApp number (with country code)" to "رقم واتساب الخاص بك (مع رمز الدولة)",
    "After sending, return here and tap “I sent it” to start the no-reply timer." to "بعد الإرسال، عد واضغط «أرسلتها» لبدء مؤقت المتابعة.",
    "I sent it · Start follow-up" to "أرسلتها · ابدأ المتابعة",
    "Could not open WhatsApp. Check the phone number and app installation." to "تعذّر فتح واتساب. تحقق من الرقم والتطبيق.",
    "Patient phone number is missing or invalid." to "رقم هاتف المريض مفقود أو غير صالح.",
    "Viber is not available. Install Viber or check the phone number." to "فايبر غير متوفر. ثبّته أو تحقق من الرقم.",
    "Viber could not open this number. Check that Viber is installed." to "تعذّر فتح الرقم في فايبر.",

    // Invoices & Payments
    "Payment history · read only" to "سجل المدفوعات · للقراءة فقط",
    "No payments recorded yet." to "لا توجد دفعات مسجلة بعد.",
    "No invoices yet" to "لا توجد فواتير بعد",
    "PAID" to "مدفوع",
    "UNPAID" to "غير مدفوع",
    "Record payment / issue receipt" to "تسجيل دفعة / إصدار إيصال",
    "Create multi-service invoice" to "إنشاء فاتورة متعددة الخدمات",
    "Service line items" to "بنود الخدمات",
    "Choose from price list" to "اختر من قائمة الأسعار",
    "Service / treatment" to "الخدمة / العلاج",
    "Service date" to "تاريخ الخدمة",
    "Tooth reference (optional)" to "رقم السن (اختياري)",
    "Status (e.g. Planned / Completed)" to "الحالة (مثل مخطط / مكتمل)",
    "Price" to "السعر",
    "Discount" to "الخصم",
    "PERCENT" to "نسبة (%)",
    "FIXED" to "مبلغ ثابت",
    "Fixed amount" to "مبلغ ثابت",
    "No discount" to "بدون خصم",
    "Discount value" to "قيمة الخصم",
    "＋ Add another service" to "＋ إضافة خدمة أخرى",
    "Invoice discount (%) applied separately per currency" to "يطبق خصم الفاتورة (%) لكل عملة على حدة",
    "Preview (separate currencies)" to "معاينة (حسب العملة)",
    "Invoice date" to "تاريخ الفاتورة",
    "Invoice notes" to "ملاحظات الفاتورة",
    "Add a patient before creating an invoice." to "أضف مريضاً قبل إنشاء الفاتورة.",
    "Complete each service name, positive price and currency before saving." to "أكمل اسم كل خدمة وسعرها وعملتها قبل الحفظ.",
    "Save invoice" to "حفظ الفاتورة",
    "Choose the currency being paid:" to "اختر عملة الدفع:",
    "Payment amount" to "مبلغ الدفع",
    "Payment date" to "تاريخ الدفع",
    "Payment note / method" to "ملاحظة / طريقة الدفع",
    "Save installment / receipt" to "حفظ الدفعة / الإيصال",
    "Add payment" to "إضافة دفعة",
    "Add treatment plan" to "إضافة خطة علاج",
    "No treatment plans yet." to "لا توجد خطط علاج بعد.",
    "Zain Iraq" to "زين العراق",

    // Clinic Accounts & Setup
    "Welcome to DentalClinics" to "مرحباً بك في DentalClinics",
    "Set up your clinic. The first account becomes its Manager." to "قم بإعداد عيادتك. سيصبح أول حساب هو المدير.",
    "Clinic name" to "اسم العيادة",
    "Manager profile" to "ملف المدير",
    "Full name" to "الاسم الكامل",
    "Professional title / specialty" to "التخصص / المسمى المهني",
    "This first setup stores a local profile only. Secure sign-in and multi-device cloud accounts will be connected in the authentication milestone." to "يتم حفظ هذا الإعداد محلياً فقط. ستُربط الحسابات السحابية لاحقاً.",
    "Clinic name, full name and email are required." to "اسم العيادة والاسم الكامل والبريد مطلوبة.",
    "Create clinic and Manager" to "إنشاء العيادة والمدير",
    "Clinic accounts" to "حسابات العيادة",
    "The Manager has full clinic access. Dentist accounts are individual profiles; secure authentication and server-side permissions are part of the cloud milestone." to "للمدير صلاحية كاملة على العيادة، وتُدار حسابات الأطباء بشكل منفصل.",
    "Manager" to "مدير",
    "Dentist" to "طبيب أسنان",
    "Active profile" to "حساب نشط",
    "Inactive profile" to "حساب غير نشط",
    "Deactivate profile" to "تعطيل الحساب",
    "Activate profile" to "تفعيل الحساب",
    "Add dentist account" to "إضافة حساب طبيب",
    "New dentist profile" to "ملف طبيب جديد",
    "Email" to "البريد الإلكتروني",
    "Specialty" to "التخصص",
    "Save profile" to "حفظ الملف"
)

private val KURDISH_DATES = mapOf(
    "January" to "کانوونی دووەم", "February" to "شوبات", "March" to "ئازار",
    "April" to "نیسان", "May" to "ئایار", "June" to "حوزەیران",
    "July" to "تەمموز", "August" to "ئاب", "September" to "ئەیلوول",
    "October" to "تشرینی یەکەم", "November" to "تشرینی دووەم", "December" to "کانوونی یەکەم",
    "Monday" to "دووشەممە", "Tuesday" to "سێشەممە", "Wednesday" to "چوارشەممە",
    "Thursday" to "پێنجشەممە", "Friday" to "هەینی", "Saturday" to "شەممە", "Sunday" to "یەکشەممە"
)

private val ARABIC_DATES = mapOf(
    "January" to "يناير", "February" to "فبراير", "March" to "مارس",
    "April" to "أبريل", "May" to "مايو", "June" to "يونيو",
    "July" to "يوليو", "August" to "أغسطس", "September" to "سبتمبر",
    "October" to "أكتوبر", "November" to "نوفمبر", "December" to "ديسمبر",
    "Monday" to "الإثنين", "Tuesday" to "الثلاثاء", "Wednesday" to "الأربعاء",
    "Thursday" to "الخميس", "Friday" to "الجمعة", "Saturday" to "السبت", "Sunday" to "الأحد"
)

internal fun localizeMonthYear(monthYear: String, language: AppLanguage): String {
    if (language == AppLanguage.ENGLISH) return monthYear
    val map = if (language == AppLanguage.KURDISH) KURDISH_DATES else ARABIC_DATES
    var result = monthYear
    map.forEach { (en, loc) ->
        if (result.contains(en)) result = result.replace(en, loc)
    }
    return result
}

internal fun trText(language: AppLanguage, english: String): String {
    return when (language) {
        AppLanguage.ENGLISH -> english
        AppLanguage.KURDISH -> KURDISH_PHRASES[english] ?: english
        AppLanguage.ARABIC -> ARABIC_PHRASES[english] ?: english
    }
}

fun tr(language: AppLanguage, key: String): String {
    val english = mapOf(
        "app" to "Dental Clinic Manager", "home" to "Dashboard", "patients" to "Patients",
        "appointments" to "Appointments", "payments" to "Payments", "treatments" to "Treatment plans",
        "language" to "Language", "addPatient" to "Register patient", "addAppointment" to "New appointment",
        "addPayment" to "Add payment", "addTreatment" to "Add treatment plan", "name" to "Patient name",
        "phone" to "Phone", "age" to "Age", "history" to "Medical history", "notes" to "Notes",
        "save" to "Save", "cancel" to "Cancel", "code" to "Patient ID", "date" to "Date (YYYY-MM-DD)",
        "time" to "Time (HH:MM)", "reason" to "Reason for visit", "status" to "Status",
        "scheduled" to "Scheduled", "completed" to "Completed", "cancelled" to "Cancelled",
        "noshow" to "No-show", "amount" to "Amount", "currency" to "Currency (IQD / USD)",
        "title" to "Treatment title", "details" to "Treatment details", "planned" to "Planned",
        "emptyPatients" to "No patients registered yet.", "emptyAppointments" to "No appointments yet.",
        "emptyPayments" to "No payments recorded yet.", "emptyTreatments" to "No treatment plans yet.",
        "today" to "Today's appointments", "totalPatients" to "Total patients", "choosePatient" to "Patient name",
        "delete" to "Delete", "markCompleted" to "Mark completed", "search" to "Search patients"
    )
    val kurdish = mapOf(
        "app" to "بەڕێوەبردنی کلینیکی ددان", "home" to "پەڕەی سەرەکی", "patients" to "نەخۆشەکان",
        "appointments" to "کاتەکان", "payments" to "پارەدانەکان", "treatments" to "پلانی چارەسەر",
        "language" to "زمان", "addPatient" to "تۆمارکردنی نەخۆش", "addAppointment" to "کاتی نوێ",
        "addPayment" to "زیادکردنی پارەدان", "addTreatment" to "زیادکردنی پلانی چارەسەر",
        "name" to "ناوی نەخۆش", "phone" to "ژمارەی مۆبایل", "age" to "تەمەن",
        "history" to "مێژووی پزیشکی", "notes" to "تێبینی", "save" to "پاشەکەوتکردن",
        "cancel" to "پاشگەزبوونەوە", "code" to "کۆدی نەخۆش", "date" to "بەروار (YYYY-MM-DD)",
        "time" to "کات (HH:MM)", "reason" to "هۆکاری سەردان", "status" to "دۆخ",
        "scheduled" to "دیاریکراو", "completed" to "تەواوکراو", "cancelled" to "هەڵوەشێنراوە",
        "noshow" to "نەهات", "amount" to "بڕی پارە", "currency" to "دراو (IQD / USD)",
        "title" to "ناونیشانی چارەسەر", "details" to "وردەکاری چارەسەر", "planned" to "پلاندانراو",
        "emptyPatients" to "هێشتا هیچ نەخۆشێک تۆمار نەکراوە.", "emptyAppointments" to "هێشتا هیچ کاتێک نییە.",
        "emptyPayments" to "هێشتا هیچ پارەدانێک تۆمار نەکراوە.", "emptyTreatments" to "هێشتا هیچ پلانی چارەسەر نییە.",
        "today" to "کاتەکانی ئەمڕۆ", "totalPatients" to "کۆی نەخۆشەکان", "choosePatient" to "ناوی نەخۆش",
        "delete" to "سڕینەوە", "markCompleted" to "نیشانەکردن وەک تەواوکراو", "search" to "گەڕان بەدوای نەخۆش"
    )
    val arabic = mapOf(
        "app" to "إدارة عيادة الأسنان", "home" to "الرئيسية", "patients" to "المرضى",
        "appointments" to "المواعيد", "payments" to "المدفوعات", "treatments" to "خطط العلاج",
        "language" to "اللغة", "addPatient" to "تسجيل مريض", "addAppointment" to "موعد جديد",
        "addPayment" to "إضافة دفعة", "addTreatment" to "إضافة خطة علاج",
        "name" to "اسم المريض", "phone" to "الهاتف", "age" to "العمر",
        "history" to "التاريخ الطبي", "notes" to "ملاحظات", "save" to "حفظ",
        "cancel" to "إلغاء", "code" to "رقم المريض", "date" to "التاريخ (YYYY-MM-DD)",
        "time" to "الوقت (HH:MM)", "reason" to "سبب الزيارة", "status" to "الحالة",
        "scheduled" to "محدد", "completed" to "مكتمل", "cancelled" to "ملغى",
        "noshow" to "لم يحضر", "amount" to "المبلغ", "currency" to "العملة (IQD / USD)",
        "title" to "عنوان العلاج", "details" to "تفاصيل العلاج", "planned" to "مخطط",
        "emptyPatients" to "لا يوجد مرضى مسجلون بعد.", "emptyAppointments" to "لا توجد مواعيد بعد.",
        "emptyPayments" to "لا توجد دفعات مسجلة بعد.", "emptyTreatments" to "لا توجد خطط علاج بعد.",
        "today" to "مواعيد اليوم", "totalPatients" to "إجمالي المرضى", "choosePatient" to "اسم المريض",
        "delete" to "حذف", "markCompleted" to "تحديد كمكتمل", "search" to "البحث عن مريض"
    )
    return when (language) {
        AppLanguage.ENGLISH -> english[key] ?: key
        AppLanguage.KURDISH -> kurdish[key] ?: english[key] ?: key
        AppLanguage.ARABIC -> arabic[key] ?: english[key] ?: key
    }
}
