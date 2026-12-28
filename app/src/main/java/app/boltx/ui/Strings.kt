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
        "empty_xray" to ("لینک vless / vmess / trojan / ss یا ساب را کپی کنید و دکمه + را بزنید" to "Copy a vless / vmess / trojan / ss link or subscription and tap +"),
        "version" to ("نسخه" to "Version"),
        "g_connection" to ("اتصال" to "Connection"),
        "exit_country" to ("کشور خروجی" to "Exit country"),
        "insta_mode" to ("حالت اینستا و یوتیوب" to "Instagram & YouTube mode"),
        "sticky_ip" to ("آی‌پی ثابت" to "Sticky IP"),
        "g_look" to ("ظاهر" to "Appearance"),
        "language" to ("زبان" to "Language"),
        "lang_name" to ("فارسی" to "English"),
        "flag_bg" to ("پرچم پس‌زمینه" to "Flag background"),
        "advanced" to ("پیشرفته" to "Advanced"),
        "kill_switch" to ("کیل سوئیچ" to "Kill switch"),
        "bypass_ir" to ("عبور برنامه‌های ایرانی" to "Bypass Iranian apps"),
        "smart_auto" to ("اتصال خودکار هوشمند" to "Smart auto-connect"),
        "smart_auto_sub" to ("برای هر شبکه جدا" to "Per network"),
        "logs" to ("لاگ‌ها" to "Logs"),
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
    )

    fun get(key: String, lang: Lang): String {
        val p = table[key] ?: return key
        return if (lang == Lang.FA) p.first else p.second
    }
}

@Composable
fun s(key: String): String = S.get(key, LocalLang.current)
