package com.dsnox.aurix

import android.content.Context
import android.graphics.Color

/** One game. Each is a small offline page in assets/games/<id>.html, made for Nova Player. */
class Game(val id: String, val name: String, val icon: String, val category: String, val from: String, val to: String,
           val fresh: Boolean = false) {
    val colors get() = intArrayOf(Color.parseColor(from), Color.parseColor(to))
}

object Games {
    val all = listOf(
        Game("g2048", "2048", "\uD83D\uDD22", "Puzzle", "#F59E0B", "#EA580C"),
        Game("snake", "Snake", "\uD83D\uDC0D", "Arcade", "#22C55E", "#15803D"),
        Game("brick", "Brick Breaker", "\uD83E\uDDF1", "Arcade", "#3B82F6", "#1D4ED8"),
        Game("cricket", "Cricket Tap", "\uD83C\uDFCF", "Arcade", "#A855F7", "#7E22CE"),
        Game("roadrush", "Road Rush", "\uD83D\uDE97", "Arcade", "#EF4444", "#B91C1C"),
        Game("skyhop", "Sky Hop", "\uD83D\uDC26", "Arcade", "#38BDF8", "#0284C7"),
        Game("moletap", "Mole Tap", "\uD83D\uDC39", "Casual", "#F97316", "#C2410C"),
        Game("memory", "Memory Match", "\uD83C\uDCCF", "Puzzle", "#EC4899", "#BE185D"),
        Game("slidepuzzle", "Slide Puzzle", "\uD83E\uDDE9", "Puzzle", "#14B8A6", "#0F766E", fresh = true),
        Game("mathquick", "Math Quick", "\u2795", "Puzzle", "#6366F1", "#4338CA", fresh = true),
        Game("tictactoe", "Tic Tac Toe", "\u274C", "Classic", "#64748B", "#334155"),
        Game("connect4", "Connect Four", "\uD83D\uDD34", "Classic", "#2563EB", "#1E3A8A", fresh = true),
        Game("tower", "Tower Stack", "\uD83C\uDFD7\uFE0F", "Casual", "#EAB308", "#A16207", fresh = true),
        Game("reflex", "Reflex Tap", "\u26A1", "Casual", "#84CC16", "#4D7C0F", fresh = true),
        Game("colorclash", "Color Clash", "\uD83C\uDFA8", "Casual", "#D946EF", "#A21CAF", fresh = true),
    )

    fun find(id: String?) = all.firstOrNull { it.id == id }
    fun inCategory(name: String) = all.filter { it.category == name }
    val recommended get() = listOf("g2048", "cricket", "snake", "brick", "roadrush", "skyhop").mapNotNull { find(it) }
    val newOnes get() = all.filter { it.fresh }

    private fun prefs(context: Context) = context.getSharedPreferences("games", Context.MODE_PRIVATE)

    fun recent(context: Context): List<Game> =
        (prefs(context).getString("recent", "") ?: "").split(',').mapNotNull { find(it) }

    fun played(context: Context, game: Game) {
        val list = listOf(game.id) + (prefs(context).getString("recent", "") ?: "").split(',').filter { it != game.id && it.isNotEmpty() }
        prefs(context).edit().putString("recent", list.take(8).joinToString(",")).apply()
    }

    fun best(context: Context, id: String) = if (find(id) == null) 0 else prefs(context).getInt("best_$id", 0)

    fun saveBest(context: Context, id: String, score: Int) {
        if (find(id) != null && score > best(context, id)) prefs(context).edit().putInt("best_$id", score).apply()
    }
}
