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
        Game("blocks", "Block Puzzle", "\uD83E\uDDF1", "Puzzle", "#6366F1", "#312E81", fresh = true),
        Game("shooter", "Space Shooter", "\uD83D\uDE80", "Arcade", "#0EA5E9", "#1E3A8A", fresh = true),
        Game("bubbles", "Bubble Pop", "\uD83D\uDD35", "Casual", "#EC4899", "#9D174D", fresh = true),
        Game("fruit", "Fruit Slash", "\uD83C\uDF4E", "Arcade", "#F97316", "#9A3412", fresh = true),
        Game("hockey", "Air Hockey", "\uD83C\uDFD2", "Classic", "#06B6D4", "#0E7490", fresh = true),
        Game("mines", "Minesweeper", "\uD83D\uDCA3", "Classic", "#3B82F6", "#1E40AF", fresh = true),
        Game("simon", "Simon Says", "\uD83C\uDFB5", "Casual", "#A855F7", "#6B21A8", fresh = true),
        Game("runner", "Neon Runner", "\uD83C\uDFC3", "Arcade", "#F43F5E", "#9F1239", fresh = true),
        Game("maze", "Maze Runner", "\uD83E\uDDED", "Puzzle", "#10B981", "#065F46", fresh = true),
        Game("sudoku", "Sudoku", "\uD83D\uDD22", "Puzzle", "#64748B", "#1E293B", fresh = true),
        Game("balloon", "Balloon Pop", "\uD83C\uDF88", "Casual", "#38BDF8", "#0369A1", fresh = true),
        Game("carrom", "Carrom Strike", "\u26AB", "Classic", "#D97706", "#78350F", fresh = true),
        Game("hoop", "Hoop Shot", "\uD83C\uDFC0", "Casual", "#F59E0B", "#B45309", fresh = true),
        Game("lights", "Lights Out", "\uD83D\uDCA1", "Puzzle", "#FACC15", "#A16207", fresh = true),
        Game("catch", "Fruit Catch", "\uD83E\uDDFA", "Casual", "#84CC16", "#3F6212", fresh = true),
    )

    fun find(id: String?) = all.firstOrNull { it.id == id }
    fun inCategory(name: String) = all.filter { it.category == name }
    val recommended get() = listOf("carrom", "fruit", "blocks", "shooter", "bubbles", "runner", "hockey", "g2048").mapNotNull { find(it) }
    val newOnes get() = all.filter { it.fresh }.reversed().take(10)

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
