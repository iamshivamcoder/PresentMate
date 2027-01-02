package com.example.presentmate.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.util.Locale

sealed class RedeemResult {
    data class Success(val coinsAdded: Int, val code: String) : RedeemResult()
    data class AlreadyRedeemed(val code: String) : RedeemResult()
    data object InvalidCode : RedeemResult()
    data object EmptyCode : RedeemResult()
}

/**
 * Persists acknowledged streak milestones, coin economy balances, Streak Freezes,
 * frozen history dates, and redeemed recharge codes per user.
 */
object StreakPreferences {

    private const val PREFS_NAME = "streak_prefs"
    private const val KEY_ACKNOWLEDGED_PREFIX = "acknowledged_milestones_"
    private const val KEY_REDEEMED_COINS_PREFIX = "redeemed_coins_"
    private const val KEY_SPENT_COINS_PREFIX = "spent_coins_"
    private const val KEY_REDEEMED_CODES_PREFIX = "redeemed_codes_"
    private const val KEY_STREAK_FREEZES_PREFIX = "streak_freezes_"
    private const val KEY_FROZEN_DATES_PREFIX = "frozen_dates_"

    private val REDEEM_CODES: Map<String, Int> = mapOf(
        "PM-STREAK-500" to 500,
        "PM-FOCUS-500" to 500,
        "PM-BOOST-500" to 500
    )

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun notifyChanged() {
        _revision.update { it + 1 }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyForUser(userId: String): String {
        val safeUserId = userId.ifBlank { "unassigned" }
        return "$KEY_ACKNOWLEDGED_PREFIX$safeUserId"
    }

    private fun keyFor(prefix: String, userId: String): String {
        val safeUserId = userId.ifBlank { "unassigned" }
        return "$prefix$safeUserId"
    }

    fun getAcknowledgedMilestones(context: Context, userId: String): Set<Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(keyForUser(userId), emptySet()) ?: emptySet()
        return stored.mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun markMilestonesAcknowledged(
        context: Context,
        userId: String,
        targetDays: Collection<Int>
    ) {
        if (targetDays.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = (getAcknowledgedMilestones(context, userId) + targetDays)
            .map { it.toString() }
            .toSet()
        prefs.edit().putStringSet(keyForUser(userId), updated).apply()
    }

    fun getRedeemedCoins(context: Context, userId: String): Int {
        return prefs(context).getInt(keyFor(KEY_REDEEMED_COINS_PREFIX, userId), 0).coerceAtLeast(0)
    }

    fun getSpentCoins(context: Context, userId: String): Int {
        return prefs(context).getInt(keyFor(KEY_SPENT_COINS_PREFIX, userId), 0).coerceAtLeast(0)
    }

    fun getRedeemedCodes(context: Context, userId: String): Set<String> {
        return prefs(context)
            .getStringSet(keyFor(KEY_REDEEMED_CODES_PREFIX, userId), emptySet())
            ?.toSet()
            ?: emptySet()
    }

    fun getStreakFreezes(context: Context, userId: String): Int {
        return prefs(context)
            .getInt(keyFor(KEY_STREAK_FREEZES_PREFIX, userId), 0)
            .coerceIn(0, StreakCalculator.MAX_STREAK_FREEZES)
    }

    fun getFrozenDates(context: Context, userId: String): Set<LocalDate> {
        val raw = prefs(context)
            .getStringSet(keyFor(KEY_FROZEN_DATES_PREFIX, userId), emptySet())
            ?: emptySet()
        return raw.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    }

    fun computeCoinBalance(context: Context, userId: String, snapshot: StreakSnapshot): Int {
        return (
            snapshot.dailyStudyCoins +
                snapshot.milestoneCoins +
                getRedeemedCoins(context, userId) -
                getSpentCoins(context, userId)
            ).coerceAtLeast(0)
    }

    fun buyStreakFreeze(context: Context, userId: String, currentBalance: Int): Boolean {
        val freezes = getStreakFreezes(context, userId)
        if (freezes >= StreakCalculator.MAX_STREAK_FREEZES ||
            currentBalance < StreakCalculator.STREAK_FREEZE_COST
        ) {
            return false
        }
        val updatedSpent = getSpentCoins(context, userId) + StreakCalculator.STREAK_FREEZE_COST
        val updatedFreezes = freezes + 1
        prefs(context).edit()
            .putInt(keyFor(KEY_SPENT_COINS_PREFIX, userId), updatedSpent)
            .putInt(keyFor(KEY_STREAK_FREEZES_PREFIX, userId), updatedFreezes)
            .apply()
        notifyChanged()
        return true
    }

    fun applyAutoFreezesIfNeeded(
        context: Context,
        userId: String,
        qualifyingDates: Set<LocalDate>,
        today: LocalDate
    ): Set<LocalDate> {
        val existingFrozen = getFrozenDates(context, userId)
        val availableFreezes = getStreakFreezes(context, userId)
        if (availableFreezes <= 0) return existingFrozen

        val latestBeforeToday = qualifyingDates
            .filter { it.isBefore(today) }
            .maxOrNull()
            ?: return existingFrozen

        val yesterday = today.minusDays(1)
        if (!latestBeforeToday.isBefore(yesterday)) {
            return existingFrozen
        }

        val missingDays = mutableListOf<LocalDate>()
        var cursor = latestBeforeToday.plusDays(1)
        while (!cursor.isAfter(yesterday)) {
            if (cursor !in qualifyingDates && cursor !in existingFrozen) {
                missingDays.add(cursor)
            }
            cursor = cursor.plusDays(1)
        }

        if (missingDays.isEmpty() || missingDays.size > availableFreezes) {
            return existingFrozen
        }

        val updatedFrozen = existingFrozen + missingDays
        val remainingFreezes = (availableFreezes - missingDays.size).coerceAtLeast(0)
        prefs(context).edit()
            .putStringSet(
                keyFor(KEY_FROZEN_DATES_PREFIX, userId),
                updatedFrozen.map { it.toString() }.toSet()
            )
            .putInt(keyFor(KEY_STREAK_FREEZES_PREFIX, userId), remainingFreezes)
            .apply()
        notifyChanged()
        return updatedFrozen
    }

    fun redeemCode(context: Context, userId: String, rawCode: String): RedeemResult {
        val normalized = rawCode.trim().uppercase(Locale.ROOT)
        if (normalized.isEmpty()) return RedeemResult.EmptyCode

        val coinsToAdd = REDEEM_CODES[normalized] ?: return RedeemResult.InvalidCode
        val redeemedCodes = getRedeemedCodes(context, userId)
        if (normalized in redeemedCodes) {
            return RedeemResult.AlreadyRedeemed(normalized)
        }

        val updatedRedeemedCoins = getRedeemedCoins(context, userId) + coinsToAdd
        val updatedCodes = redeemedCodes + normalized
        prefs(context).edit()
            .putInt(keyFor(KEY_REDEEMED_COINS_PREFIX, userId), updatedRedeemedCoins)
            .putStringSet(keyFor(KEY_REDEEMED_CODES_PREFIX, userId), updatedCodes)
            .apply()
        notifyChanged()
        return RedeemResult.Success(coinsAdded = coinsToAdd, code = normalized)
    }
}
