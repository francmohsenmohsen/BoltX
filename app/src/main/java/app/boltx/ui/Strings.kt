package app.boltx.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

enum class Lang { FA, EN }

val LocalLang = staticCompositionLocalOf { Lang.FA }

/** Tiny in-app string table. Persian is the default; English secondary. */
object S {
    private val table: Map<String, Pair<String, String>> = mapOf(
        "tab_home" to ("خانه" to "Home"),
        "tab_protocols" to ("پروتکل‌ها" to "Protocols"),
        "tab_xray" to ("ایکسری" to "Xray"),
        "tab_settings" to ("تنظیمات" to "Settings"),
        "connected" to ("متصل" to "Connected"),
        "connecting" to ("در حال اتصال" to "Connecting"),
        "disconnected" to ("قطع" to "Disconnected"),
        "tap_connect" to ("برای اتصال لمس کنید" to "Tap to connect"),
        "auto" to ("هوشمند" to "Auto"),
        "connect_with" to ("اتصال با این پروتکل" to "Connect with this"),
        "selected" to ("انتخاب‌شده" to "Selected"),
        "ms" to ("ms" to "ms"),
        "timeout" to ("timeout" to "timeout"),
        "all" to ("همه" to "All"),
        "manual" to ("دستی" to "Manual"),
        "xray_title" to ("کانفیگ‌های ایکسری" to "Xray configs"),
        "import_clip" to ("وارد کردن از کلیپ‌بورد" to "Import from clipboard"),
        "imported" to ("کانفیگ اضافه شد" to "configs added"),
        "nothing_imported" to ("لینک معتبری پیدا نشد" to "No valid link found"),
        "empty_xray" to ("دکمه + را بزنید: از کلیپ‌بورد، لینک ساب یا QR" to "Tap +: from clipboard, a subscription URL or a QR code"),
        "version" to ("نسخه" to "Version"),
        "g_connection" to ("اتصال" to "Connection"),
        "g_look" to ("ظاهر" to "Appearance"),
        "language" to ("زبان" to "Language"),
        "lang_name" to ("فارسی" to "English"),
        "flag_bg" to ("پرچم پس‌زمینه" to "Flag background"),
        "advanced" to ("پیشرفته" to "Advanced"),
        "kill_switch" to ("کیل سوئیچ" to "Kill switch"),
        "kill_switch_sub" to ("VPN همیشه روشن در تنظیمات اندروید" to "Always-on VPN in Android settings"),
        "bypass_ir" to ("سایت‌ها و برنامه‌های ایرانی مستقیم" to "Iranian sites & apps go direct"),
        "bypass_ir_sub" to ("برای همه هسته‌ها" to "For every core"),
        "smart_auto" to ("اتصال خودکار هوشمند" to "Smart auto-connect"),
        "smart_auto_sub" to ("هسته‌ای که در هر شبکه جواب داده اول امتحان می‌شود" to "The core that worked on each network is tried first"),
        "logs" to ("لاگ‌ها" to "Logs"),
        "import_file" to ("از فایل (JSON یا لینک)" to "From file (JSON or links)"),
        "sub_quota" to ("مصرف" to "Used"),
        "sub_expires" to ("انقضا" to "Expires"),
        "log_app" to ("برنامه/VPN" to "App/VPN"),
        "logs_sub" to ("لاگ جدا برای ایکسری، WARP، لنترن، گپ، فاکس و برنامه" to "Separate logs for Xray, WARP, Lantern, Geph, Foxx and the app"),
        "exit_ip" to ("آی‌پی خروجی" to "Exit IP"),
        "choose_country" to ("انتخاب کشور" to "Choose country"),
        "search" to ("جستجو" to "Search"),
        "ping_all" to ("تست پینگ" to "Ping all"),
        "sort" to ("مرتب‌سازی" to "Sort"),
        "core_settings" to ("تنظیمات هسته" to "Core settings"),
        "more" to ("بیشتر" to "More"),
        "reset_defaults" to ("بازگشت به پیش‌فرض" to "Reset to defaults"),
        "close" to ("بستن" to "Close"),
        "add" to ("افزودن" to "Add"),
        "soon" to ("به‌زودی" to "Coming soon"),
        "ready" to ("آماده" to "Ready"),
        "need_vpn_perm" to ("اجازه VPN داده نشد" to "VPN permission was not granted"),
        "mock_note" to ("نسخه نمایشی رابط کاربری" to "UI preview build"),
        "no_settings" to ("این هسته هنوز تنظیماتی ندارد" to "This core has no settings yet"),
        "auto_location" to ("مکان خودکار" to "Automatic location"),
        "nearest_pop" to ("نزدیک‌ترین سرور" to "Nearest server"),
        "add_sub" to ("افزودن لینک ساب" to "Add subscription URL"),
        "scan_qr" to ("اسکن QR" to "Scan QR code"),
        "qr_image" to ("QR از عکس" to "QR from an image"),
        "delay_test" to ("تست تأخیر واقعی" to "Real delay test"),
        "tcping" to ("TCPing" to "TCPing"),
        "sort_result" to ("مرتب‌سازی بر اساس نتیجه" to "Sort by result"),
        "update_sub" to ("به‌روزرسانی این ساب" to "Update this subscription"),
        "update_all_subs" to ("به‌روزرسانی همه ساب‌ها" to "Update all subscriptions"),
        "remove_dupes" to ("حذف تکراری‌ها" to "Remove duplicates"),
        "remove_invalid" to ("حذف ناموفق‌ها (بعد از تست)" to "Remove failed (after a test)"),
        "export_clip" to ("کپی همه در کلیپ‌بورد" to "Export to clipboard"),
        "find_selected" to ("پیدا کردن انتخاب‌شده" to "Find selected"),
        "delete_group" to ("حذف این گروه" to "Delete this group"),
        "confirm_delete_all" to ("همه کانفیگ‌ها و ساب‌ها حذف شوند؟" to "Delete every config and subscription?"),
        "confirm_delete_group" to ("این گروه حذف شود:" to "Delete this group:"),
        "removed" to ("حذف شد" to "removed"),
        "copied" to ("کپی شد" to "Copied"),
        "no_selected" to ("کانفیگی انتخاب نشده" to "No config selected"),
        "sub_failed" to ("دریافت ساب نشد:" to "Subscription failed:"),
        "updating" to ("در حال دریافت ساب…" to "Updating subscription…"),
        "testing" to ("در حال تست…" to "Testing…"),
        "no_match" to ("چیزی پیدا نشد" to "No match"),
        "search_configs" to ("جستجوی نام، آدرس یا پروتکل" to "Search name, address or protocol"),
        "in_ms" to ("در %d میلی‌ثانیه" to "in %d ms"),
        "cancel" to ("انصراف" to "Cancel"),
        "save" to ("ذخیره" to "Save"),
        "edit" to ("ویرایش" to "Edit"),
        "edit_config" to ("ویرایش کانفیگ" to "Edit config"),
        "share" to ("اشتراک‌گذاری" to "Share"),
        "copy_link" to ("کپی لینک" to "Copy link"),
        "delete" to ("حذف" to "Delete"),
        "remark" to ("نام" to "Name"),
        "link" to ("لینک" to "Link"),
        "sub_name" to ("نام گروه" to "Group name"),
        "sub_name_hint" to ("مثلاً iproxi" to "e.g. iproxi"),
        "sub_url" to ("لینک ساب" to "Subscription URL"),
    )

    fun get(key: String, lang: Lang): String {
        val p = table[key] ?: return key
        return if (lang == Lang.FA) p.first else p.second
    }
}

@Composable
fun s(key: String): String = S.get(key, LocalLang.current)

/** Inline bilingual text for screens whose copy is not shared (Persian first). */
@Composable
fun tr(fa: String, en: String): String = if (LocalLang.current == Lang.FA) fa else en
