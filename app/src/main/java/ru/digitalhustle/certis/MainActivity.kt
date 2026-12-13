package ru.digitalhustle.certis

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import ru.digitalhustle.certis.account.AccountViewModel
import ru.digitalhustle.certis.ui.AppLanguage
import ru.digitalhustle.certis.ui.CertisApp
import ru.digitalhustle.certis.ui.theme.CertisTheme

class MainActivity : AppCompatActivity() {
    private val account by viewModels<AccountViewModel>()
    private val appearance by lazy { getSharedPreferences("certis_appearance", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(
            if (appearance.contains(DARK_THEME)) nightMode(appearance.getBoolean(DARK_THEME, false))
            else AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        )
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CertisTheme {
                CertisApp(account, onLanguageChange = ::selectLanguage, onThemeChange = ::selectTheme)
            }
        }
    }

    private fun selectLanguage(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }

    private fun selectTheme(dark: Boolean) {
        appearance.edit().putBoolean(DARK_THEME, dark).apply()
        AppCompatDelegate.setDefaultNightMode(nightMode(dark))
    }

    private fun nightMode(dark: Boolean): Int =
        if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO

    private companion object {
        const val DARK_THEME = "dark_theme"
    }
}
