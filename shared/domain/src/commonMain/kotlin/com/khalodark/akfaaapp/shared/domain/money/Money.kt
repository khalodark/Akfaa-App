package com.khalodark.akfaaapp.shared.domain.money

import kotlin.jvm.JvmInline

/** An amount in fils (1 JOD = 1000 fils). Signed, so ledgers can hold debits and credits. */
@JvmInline
value class Money(val fils: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(fils + other.fils)
    operator fun minus(other: Money) = Money(fils - other.fils)
    operator fun unaryMinus() = Money(-fils)
    override fun compareTo(other: Money) = fils.compareTo(other.fils)

    /** [rate] of this amount, rounded half up (away from zero) to the nearest fils. */
    fun share(rate: BasisPoints): Money {
        val scaled = kotlin.math.abs(fils) * rate.value
        val rounded = (scaled + BasisPoints.SCALE / 2) / BasisPoints.SCALE
        return Money(if (fils < 0) -rounded else rounded)
    }

    companion object {
        val ZERO = Money(0)
        private const val FILS_PER_JOD = 1_000L

        /** Whole dinars, for settings and tests. */
        fun jod(dinars: Long) = Money(dinars * FILS_PER_JOD)

        /** The larger of zero and [amount]. */
        fun atLeastZero(amount: Money) = if (amount < ZERO) ZERO else amount
    }
}

/** A rate in basis points: 2000 = 20%. Stored as an int, so it never rounds. */
@JvmInline
value class BasisPoints(val value: Int) {
    init {
        require(value in 0..SCALE) { "a rate is between 0 and $SCALE basis points" }
    }

    companion object {
        const val SCALE = 10_000
        val HALF = BasisPoints(SCALE / 2)
        val FULL = BasisPoints(SCALE)
    }
}
