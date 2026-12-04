package cn.bin.busic.ui.screens

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import cn.bin.busic.R
import cn.bin.busic.model.OpenSourceComponent
import cn.bin.busic.ui.components.MiniPlayerDockContentPadding
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun AboutScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val versionName = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).versionName
    }
    val logo = remember(context) {
        context.applicationInfo.loadIcon(context.packageManager).toBitmap(width = 256, height = 256).asImageBitmap()
    }
    val cardModifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)

    AboutPage(stringResource(R.string.settings_about_title), onBack) {
        item(key = "appIdentity") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(bitmap = logo, contentDescription = null, modifier = Modifier.size(88.dp))
                Text(text = stringResource(R.string.app_name), style = MiuixTheme.textStyles.title2)
                if (versionName != null) {
                    Text(
                        text = stringResource(R.string.about_version, versionName),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        item(key = "developer") {
            Card(modifier = cardModifier, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.about_developer),
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "binbin323",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        item(key = "credits") {
            SmallTitle(text = stringResource(R.string.about_credits))
            Card(modifier = cardModifier) {
                ArrowPreference(
                    title = OpenSourceComponent.MIUIX.displayName,
                    summary = stringResource(R.string.about_miuix_summary),
                    onClick = {
                        try {
                            uriHandler.openUri("https://github.com/compose-miuix-ui/miuix")
                        } catch (_: IllegalArgumentException) {
                            Toast.makeText(context, R.string.about_open_link_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        item(key = "licenses") {
            Card(modifier = cardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.about_open_source_licenses),
                    summary = stringResource(R.string.about_open_source_summary),
                    onClick = onOpenLicenses
                )
            }
        }
    }
}

@Composable
internal fun OpenSourceLicensesScreen(onBack: () -> Unit, onOpenLicense: (OpenSourceComponent) -> Unit) {
    AboutPage(stringResource(R.string.about_open_source_licenses), onBack) {
        item(key = "components") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                OpenSourceComponent.entries.forEach { component ->
                    ArrowPreference(
                        title = component.displayName,
                        summary = component.licenseName,
                        onClick = { onOpenLicense(component) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun OpenSourceLicenseScreen(component: OpenSourceComponent, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val licenseText = remember(resources, component) {
        resources.openRawResource(component.licenseText).bufferedReader().use { it.readText() }
            .trim().split(Regex("\\R[ \\t]*\\R"))
            .joinToString("\n\n") { paragraph -> paragraph.lineSequence().joinToString(" ") { it.trim() } }
    }
    AboutPage(component.displayName, onBack) {
        item(key = "licenseText") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                SelectionContainer {
                    Text(text = licenseText, style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
}

@Composable
private fun AboutPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = title,
                largeTitle = title,
                expandable = true,
                progressiveBlur = false,
                backdrop = null,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp)) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = rememberExtraPaddingValues(padding, extraTop = 8.dp, extraBottom = MiniPlayerDockContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}
