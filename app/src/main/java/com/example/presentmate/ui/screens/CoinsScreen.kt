package com.example.presentmate.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentmate.data.RedeemResult
import com.example.presentmate.data.StreakCalculator
import com.example.presentmate.data.StreakMilestone
import com.example.presentmate.data.StreakSnapshot
import com.example.presentmate.ui.components.CoinGold
import com.example.presentmate.ui.components.CoinGoldDark
import com.example.presentmate.ui.components.StreakFreezeBlue
import com.example.presentmate.ui.components.StreakFreezeDeep
import com.example.presentmate.ui.components.StreakGold
import com.example.presentmate.ui.components.StreakOrange
import com.example.presentmate.ui.components.StreakSuccessGreen
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.viewmodel.OverviewViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun CoinsScreen(
    viewModel: OverviewViewModel = hiltViewModel(),
    onNavigateToStreaks: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snapshot = uiState.streakSnapshot
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "coin_hero_card") {
                CoinBalanceHeroCard(
                    snapshot = snapshot,
                    coinBalance = uiState.coinBalance,
                    redeemedCoins = uiState.redeemedCoins,
                    spentCoins = uiState.spentCoins,
                    onNavigateToStreaks = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNavigateToStreaks()
                    }
                )
            }

            item(key = "streak_freeze_shop_card") {
                StreakFreezeShopCard(
                    coinBalance = uiState.coinBalance,
                    streakFreezes = uiState.streakFreezes,
                    onBuyFreeze = {
                        val purchased = viewModel.buyStreakFreeze()
                        haptic.performHapticFeedback(
                            if (purchased) HapticFeedbackType.LongPress
                            else HapticFeedbackType.TextHandleMove
                        )
                        scope.launch {
                            if (purchased) {
                                val equipped = (uiState.streakFreezes + 1)
                                    .coerceAtMost(StreakCalculator.MAX_STREAK_FREEZES)
                                snackbarHostState.showSnackbar(
                                    "Streak Freeze equipped! ($equipped/${StreakCalculator.MAX_STREAK_FREEZES})"
                                )
                            } else {
                                snackbarHostState.showSnackbar(
                                    "Unable to buy Streak Freeze right now."
                                )
                            }
                        }
                    }
                )
            }

            item(key = "recharge_code_card") {
                RechargeCodeCard(
                    onRedeem = { code ->
                        val result = viewModel.redeemCode(code)
                        haptic.performHapticFeedback(
                            if (result is RedeemResult.Success) HapticFeedbackType.LongPress
                            else HapticFeedbackType.TextHandleMove
                        )
                        if (result is RedeemResult.Success) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "+${result.coinsAdded} coins added to your wallet!"
                                )
                            }
                        }
                        result
                    }
                )
            }

            item(key = "how_to_earn_card") {
                HowToEarnCoinsCard(milestones = snapshot.milestones)
            }

            item(key = "coins_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        )
    }
}

@Composable
private fun CoinsThemedCard(
    borderColor: Color,
    accentBrush: Brush? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val resolvedBorder = if (isVibrant) {
        BorderStroke(1.dp, borderColor.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, borderColor.copy(alpha = 0.42f))
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = resolvedBorder,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isVibrant) 0.dp else 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .then(
                    if (accentBrush != null) Modifier.background(accentBrush)
                    else Modifier
                )
        ) {
            content()
        }
    }
}

@Composable
private fun CoinBalanceHeroCard(
    snapshot: StreakSnapshot,
    coinBalance: Int,
    redeemedCoins: Int,
    spentCoins: Int,
    onNavigateToStreaks: () -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "coin_hero_pulse")
    val coinScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coin_scale"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coin_glow_alpha"
    )

    val glowBrush = remember {
        Brush.radialGradient(
            colors = listOf(
                StreakGold.copy(alpha = 0.55f),
                CoinGold.copy(alpha = 0.20f),
                Color.Transparent
            )
        )
    }
    val headerTint = remember {
        Brush.verticalGradient(
            colors = listOf(CoinGold.copy(alpha = 0.14f), Color.Transparent)
        )
    }
    val coinTextColor = if (isVibrant) StreakGold else CoinGoldDark

    CoinsThemedCard(
        borderColor = CoinGold,
        accentBrush = headerTint
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .graphicsLayer {
                            scaleX = coinScale
                            scaleY = coinScale
                            alpha = glowAlpha
                        }
                        .clip(CircleShape)
                        .background(glowBrush)
                )
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .graphicsLayer {
                            scaleX = coinScale
                            scaleY = coinScale
                        }
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(StreakGold, CoinGoldDark))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MonetizationOn,
                        contentDescription = "Coins balance",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "$coinBalance",
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = coinTextColor
            )
            Text(
                text = if (coinBalance == 1) "coin available" else "coins available",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoinStatPill(
                    label = "Daily Study",
                    value = "+${snapshot.dailyStudyCoins}",
                    accent = StreakSuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                CoinStatPill(
                    label = "Milestones",
                    value = "+${snapshot.milestoneCoins}",
                    accent = StreakOrange,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoinStatPill(
                    label = "Redeemed",
                    value = "+$redeemedCoins",
                    accent = coinTextColor,
                    modifier = Modifier.weight(1f)
                )
                CoinStatPill(
                    label = "Spent",
                    value = "-$spentCoins",
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(onClick = onNavigateToStreaks) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = StreakOrange,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "View Streaks",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CoinStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (isVibrant) {
            Color.White.copy(alpha = 0.06f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isVibrant) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        } else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StreakFreezeShopCard(
    coinBalance: Int,
    streakFreezes: Int,
    onBuyFreeze: () -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val isAtMax = streakFreezes >= StreakCalculator.MAX_STREAK_FREEZES
    val canAfford = coinBalance >= StreakCalculator.STREAK_FREEZE_COST
    val canBuy = !isAtMax && canAfford
    val freezeAccent = if (isVibrant) StreakFreezeBlue else StreakFreezeDeep
    val buttonLabel = when {
        isAtMax -> "Max Equipped (${StreakCalculator.MAX_STREAK_FREEZES}/${StreakCalculator.MAX_STREAK_FREEZES})"
        !canAfford -> "Need ${StreakCalculator.STREAK_FREEZE_COST - coinBalance} more coins"
        else -> "Buy · ${StreakCalculator.STREAK_FREEZE_COST} Coins"
    }

    CoinsThemedCard(borderColor = StreakFreezeBlue) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = freezeAccent
                )
                Text(
                    text = "Streak Freeze Shop",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (isVibrant) {
                    Color.White.copy(alpha = 0.05f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(1.dp, StreakFreezeBlue.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(StreakFreezeBlue, StreakFreezeDeep))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AcUnit,
                                contentDescription = "Streak Freeze",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Streak Freeze",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = StreakFreezeBlue.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "$streakFreezes / ${StreakCalculator.MAX_STREAK_FREEZES} Equipped",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = freezeAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Auto-protects your active streak when you miss a study day. One freeze is consumed automatically per missed day.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = onBuyFreeze,
                        enabled = canBuy,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StreakFreezeDeep,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AcUnit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = buttonLabel,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RechargeCodeCard(
    onRedeem: (String) -> RedeemResult
) {
    val isVibrant = LocalIsVibrantTheme.current
    val goldAccent = if (isVibrant) StreakGold else CoinGoldDark
    var codeInput by remember { mutableStateOf("") }
    var lastResult by remember { mutableStateOf<RedeemResult?>(null) }

    fun submitCode() {
        val result = onRedeem(codeInput)
        lastResult = result
        if (result is RedeemResult.Success) {
            codeInput = ""
        }
    }

    CoinsThemedCard(borderColor = CoinGold) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ConfirmationNumber,
                    contentDescription = null,
                    tint = goldAccent
                )
                Text(
                    text = "Recharge Coins with Code",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Have a recharge code? Enter it below to top up your coin balance.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = {
                        codeInput = it.uppercase(Locale.ROOT)
                        if (lastResult != null) lastResult = null
                    },
                    placeholder = {
                        Text(
                            text = "Enter code (e.g. PM-XXXX-500)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitCode() }),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { submitCode() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoinGoldDark,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(text = "Redeem", fontWeight = FontWeight.Bold)
                }
            }

            AnimatedVisibility(
                visible = lastResult != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140))
            ) {
                lastResult?.let { result ->
                    Spacer(modifier = Modifier.height(10.dp))
                    RedeemFeedbackBanner(result = result)
                }
            }
        }
    }
}

@Composable
private fun RedeemFeedbackBanner(result: RedeemResult) {
    val isVibrant = LocalIsVibrantTheme.current
    val (message, color) = when (result) {
        is RedeemResult.Success ->
            "+${result.coinsAdded} coins added! (${result.code})" to
                if (isVibrant) Color(0xFF4ADE80) else StreakSuccessGreen
        is RedeemResult.AlreadyRedeemed ->
            "Code ${result.code} has already been redeemed." to
                if (isVibrant) Color(0xFFFBBF24) else CoinGoldDark
        RedeemResult.InvalidCode ->
            "Invalid recharge code. Please check and try again." to MaterialTheme.colorScheme.error
        RedeemResult.EmptyCode ->
            "Please enter a recharge code." to MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun HowToEarnCoinsCard(milestones: List<StreakMilestone>) {
    val isVibrant = LocalIsVibrantTheme.current
    val coinTint = if (isVibrant) StreakGold else CoinGoldDark
    val successTint = if (isVibrant) Color(0xFF4ADE80) else StreakSuccessGreen

    CoinsThemedCard(borderColor = MaterialTheme.colorScheme.outlineVariant) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stars,
                    contentDescription = null,
                    tint = StreakOrange
                )
                Text(
                    text = "How to Earn Coins",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            EarnCoinRow(
                icon = Icons.Rounded.CalendarToday,
                iconTint = MaterialTheme.colorScheme.primary,
                title = "Qualifying study day",
                subtitle = "Complete at least 1 minute of focus time",
                rewardText = "+${StreakCalculator.COINS_PER_STUDY_DAY}",
                rewardTint = coinTint
            )

            milestones.forEach { milestone ->
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                EarnCoinRow(
                    icon = if (milestone.isUnlocked) Icons.Rounded.CheckCircle else Icons.Rounded.EmojiEvents,
                    iconTint = if (milestone.isUnlocked) successTint else StreakOrange,
                    title = "${milestone.targetDays}-day streak · ${milestone.title}",
                    subtitle = if (milestone.isUnlocked) "Already earned" else milestone.description,
                    rewardText = "+${milestone.rewardPoints}",
                    rewardTint = if (milestone.isUnlocked) successTint else coinTint
                )
            }
        }
    }
}

@Composable
private fun EarnCoinRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    rewardText: String,
    rewardTint: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = rewardTint.copy(alpha = 0.14f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.MonetizationOn,
                    contentDescription = null,
                    tint = rewardTint,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = rewardText,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = rewardTint
                )
            }
        }
    }
}
