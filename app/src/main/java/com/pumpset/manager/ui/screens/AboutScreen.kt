package com.pumpset.manager.ui.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.R
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.SectionLabel
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon

private val features = listOf(
    "timer" to "Live pump timer that keeps running in the background and after a restart",
    "person.2" to "Unlimited customers, each with their own hours, bills and payments",
    "doc.text" to "Automatic bills in rupees: PDF, WhatsApp, print and share",
    "drop" to "Oil purchases, stock and four ways to deduct oil from a bill",
    "chart.bar" to "Dashboard charts and daily to yearly reports as PDF or CSV",
    "externaldrive" to "Offline backup and restore. Your data never leaves the phone",
)

@Composable
fun AboutScreen(nav: Navigator, bottomPad: Dp) {
    val context = LocalContext.current
    val version = remember {
        try {
            val manager = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= 33) {
                manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION") manager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }
    PumpPage(bg = Bg.ABOUT, title = "About", onBack = { nav.pop() }, bottomPadding = bottomPad) {
        item(key = "logo") {
            Panel(spacing = 10.dp, padding = 22.dp) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(132.dp).clip(RoundedCornerShape(30.dp)).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painterResource(R.drawable.logo_pumpset), "PumpSet Manager Pro logo",
                            Modifier.size(120.dp), contentScale = ContentScale.Fit,
                        )
                    }
                }
                Text(
                    "PumpSet Manager Pro", style = IosTypography.title2, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                MutedText("Version $version", Modifier.fillMaxWidth())
                Text(
                    "Pump hours, billing and payments for pump-set operators, fully offline.",
                    style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "features-label") { SectionLabel("What it does") }
        item(key = "features") {
            Panel(spacing = 14.dp) {
                features.forEach { (symbol, text) ->
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Top) {
                        SfIcon(symbol, null, size = 24.dp, tint = LocalGlassColors.current.accent)
                        Text(
                            text, style = IosTypography.subheadline, color = LocalGlassColors.current.content,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }
        item(key = "tech") {
            Panel(spacing = 8.dp) {
                DataRow("Interface", "Glasmio 0.1.7 Liquid Glass")
                DataRow("Storage", "On this phone only (SQLite)")
                DataRow("Currency", "Indian rupee")
                DataRow("Android", "12 or newer")
            }
        }
    }
}
