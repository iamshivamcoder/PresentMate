package com.example.presentmate.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class ChangelogEntry(
    val version: String,
    val date: String,
    val isLatest: Boolean = false,
    val changes: List<String>
)

private val changelog = listOf(
    ChangelogEntry(
        version = "2.2.0.4",
        date = "02 Jan 2027",
        isLatest = true,
        changes = listOf(
            "🗺️ Switched Location map tiles to CartoDB (Light Voyager / Dark Matter) for reliable crisp rendering across themes",
            "🪙 Split Coins & Shop into its own dedicated screen with balance hero, Streak Freeze shop, recharge codes, and earn guide",
            "🔥 Focused Streak Insights screen on your flame, milestones, calendar, and interactive trends with direct shop link",
            "📅 Made Home attendance history collapsible by month (collapsed by default) with session count, total hours, and live badge",
            "📥 Added quick CSV import button directly inside AI Chat",
            "🤖 Improved Gemini Helium / Gemini 4 Hydrogen reliability and model fallback handling",
            "✨ Added smooth cold-launch PresentMate opening animation with zero white flash",
            "✅ Added 30+ new unit tests covering notifications, activity verification, location, and Gemini API flows"
        )
    ),
    ChangelogEntry(
        version = "2.2.0.3",
        date = "02 Jan 2027",
        isLatest = false,
        changes = listOf(
            "📍 Smart geofence exit confirmation dialog — choose when a session ends right from the notification",
            "🐸 Upgraded Home animations — smoother arc-leaping frog timer, pulsing active pad, animated river bar, and idle motivational hero card",
            "📋 True virtualized attendance timeline with capped rails, pulsing ongoing dot, 12h/24h time support, and compact action menus",
            "🧭 Redesigned sidebar drawer with profile header, NAVIGATE & ACCOUNT sections (Profile, Changelog, Streak Insights, Help), and version footer",
            "⚡ Snappier screen transitions across tabs and detail views plus faster cold startup",
            "📊 Streamlined Overview screen and animated streak/coin top-bar badges",
            "🚀 App-wide smoothness fixes — eliminated per-frame blurs, allocations, layout offsets, and background polling loops",
            "👤 Profile screen edge-to-edge fix with real save feedback and reactive account updates",
            "♻️ Polished Recycle Bin and collapsible cards with haptics and Vibrant theme styling",
            "🔤 Added missing Space Grotesk display typography scales and polished shared UI controls"
        )
    ),
    ChangelogEntry(
        version = "2.2.0.2",
        date = "02 Jan 2027",
        isLatest = false,
        changes = listOf(
            "🤖 Fixed AI Chat and upgraded Gemini to latest Gemini 4 Hydrogen with automatic model fallback",
            "🔥 Moved Streak shortcut to a live top-right button on the Home screen",
            "🪙 Added Duolingo-style Coins, Streak Freezes (auto-protect missed days), and Recharge Code redemption",
            "👣 Replaced hardcoded Activity meters with live step sensor meters, permissions, and working notifications"
        )
    ),
    ChangelogEntry(
        version = "2.2",
        date = "09 Aug 2026",
        isLatest = false,
        changes = listOf(
            "🔥 Study Streak feature: Build consistency with automated streak tracking based on your attendance",
            "🏆 Milestone badges: Unlock new achievement badges for 3, 7, 14, 21, and 30 day streaks",
            "🎁 Rewards system: Earn points as you hit new streak milestones to keep the motivation high",
            "📈 Streak Insights: Interactive calendar and graph to visualize your study patterns",
            "🛠️ Reliability fixes: Drive restore migrations, chart calculations, Recycle Bin, time edits, and navigation chrome"
        )
    ),
    ChangelogEntry(
        version = "2.1",
        date = "01 Aug 2026",
        isLatest = false,
        changes = listOf(
            "🎨 Vibrant Theme Mode with gradient backgrounds and modern aesthetics",
            "🎯 Weekly Goal adjustments: Slider mapped to 40-80 hours with new current week logic",
            "🤖 AI Model switcher now displays confirmation dialog",
            "🔔 Fixed Session notifications to suppress if a session is already active",
            "🕒 Upgraded to modern Clock-style Time Pickers for session adjustments",
            "📝 AI Chat now supports full Markdown rendering for rich text formatting"
        )
    ),
    ChangelogEntry(
        version = "2.0",
        date = "06 Jul 2026",
        isLatest = false,
        changes = listOf(
            "💬 AI Chat History — ChatGPT-style persistent conversations with New Chat & History browser",
            "📊 Modern Interactive Charts — Bezier curves, scrubbing tooltips, haptic feedback, MIN/MAX badges",
            "🎯 Goal-Based Chart Colors — Green for met goals, red for missed sessions",
            "📅 Monthly Collapsible Daily Breakdown — grouped by month with expand/collapse",
            "📈 Study Trends moved above Daily Breakdown for better overview flow",
            "👣 Fixed Activity Screen step sync — correct delta calculation & wider morning/evening windows",
            "☁️ Google Drive Backup — fixed schema compatibility for DB version 9",
            "🔧 Activity Screen now shows most recent sync regardless of type"
        )
    ),
    ChangelogEntry(
        version = "1.9",
        date = "29 May 2026",
        isLatest = false,
        changes = listOf(
            "⚡ 30-Point Performance & UX Optimizations",
            "🧠 Improved AI Context Awareness (understands your full study history)",
            "📊 2 New Data Charts (Pie & Line Trend) in Overview",
            "☁️ Resolved Google Drive Backup crashes for non-email accounts"
        )
    ),
    ChangelogEntry(
        version = "1.8",
        date = "28 May 2026",
        isLatest = false,
        changes = listOf(
            "👥 Multi-User Data Isolation with safe Room Migrations",
            "☁️ Secure Google Drive AppData backup & restore integration",
            "🤖 Enhanced AI Chatbot with theme-adaptive styling and custom suggestions",
            "👣 Fixed step detection synchronization and activity notifications",
            "🔒 Improved user credentials validation on login"
        )
    ),
    ChangelogEntry(
        version = "1.7",
        date = "28 May 2026",
        isLatest = false,
        changes = listOf(
            "🚀 Complete CI/CD Pipeline with GitHub Actions",
            "☁️ Automated Cloud APK builds & remote distribution",
            "🔥 Firebase App Distribution and Crashlytics integration",
            "🔒 Secure GitHub Secrets authentication"
        )
    ),
    ChangelogEntry(
        version = "1.6",
        date = "15 Mar 2026",
        isLatest = false,
        changes = listOf(
            "🛠️ Finalized AI Chat: Fixed floaty text bar & model logic (v1.5-flash-latest)",
            "🛠️ Graph Optimization: Clutter-free Monthly/Yearly views",
            "✨ Activity Verification: Step-tracker based study grounding (UI)",
            "✨ Weekly Goal: Added confirmation dialog for goal changes",
            "✨ Notifications: Scheduled custom reminders now listed as cards",
            "✨ Added 'Progress Report' reminder notification preference",
            "✨ Modernized Help Screen with visual cards",
            "✨ Automatic Geofence Tracking toggle fully synced",
            "📋 Removed Whitelist Keywords from Calendar Sync"
        )
    ),
    ChangelogEntry(
        version = "1.4",
        date = "01 Mar 2026",
        changes = listOf(
            "✅ Daily 'Started the session?' notification at 9:30 AM (Mon–Sat)",
            "📱 Home screen is now fully scrollable",
            "📅 Calendar sync: Visual schedule section after import",
            "⚙️ New Preferences screen with notification tweaking",
            "🔔 Change reminder time, check permissions, troubleshoot",
            "🤖 AI Assistant: multi-platform API key support (Gemini, OpenRouter, Groq, Cohere)",
            "💬 Floating AI chat button on Home screen",
            "📋 This changelog screen"
        )
    ),
    ChangelogEntry(
        version = "1.3",
        date = "10 Feb 2026",
        changes = listOf(
            "🗓️ Google Calendar sync for study sessions",
            "🤖 AI attendance sheet processing with Gemini",
            "📊 Study checkpoint notifications after calendar events",
            "⚡ Auto attendance marking via geofence exit"
        )
    ),
    ChangelogEntry(
        version = "1.2",
        date = "15 Jan 2026",
        changes = listOf(
            "📍 Location picker with map support (OpenStreetMap)",
            "🗺️ Improved MapView stability and performance",
            "🔍 Search history for location picker",
            "💾 Saved places for quick geofence setup"
        )
    ),
    ChangelogEntry(
        version = "1.1",
        date = "10 Dec 2025",
        changes = listOf(
            "🎉 Initial release of PresentMate",
            "⏱️ Manual attendance tracking (Time In / Time Out)",
            "📊 Attendance overview and statistics",
            "📁 CSV export and import",
            "🗑️ Recycle bin for deleted records",
            "📍 Geofence auto-tracking",
            "🤖 Quick Settings tile for session control"
        )
    )
)

@Composable
fun ChangelogScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Header
            Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.NewReleases,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        "What's New",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "PresentMate release history",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }

        items(changelog, key = { it.version }) { entry ->
            ChangelogCard(entry)
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ChangelogCard(entry: ChangelogEntry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (entry.isLatest)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else
                MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (entry.isLatest) 4.dp else 0.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "v${entry.version}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (entry.isLatest) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                "LATEST",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    entry.date,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))

            entry.changes.forEach { change ->
                key(change) {
                    Text(
                        change,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}
