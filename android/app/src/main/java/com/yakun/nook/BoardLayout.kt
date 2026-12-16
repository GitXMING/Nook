package com.yakun.nook

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class BoardTemplate(val title: String) {
    Overview("综合看板"), System("系统监控"), Usage("AI 用量"), Custom("自定义")
}

enum class TileKind(val title: String) {
    Cpu("CPU"), Memory("内存"), Network("网速"), Quota("订阅额度"),
    Tokens("今日 Token"), Calls("调用次数"), Clock("时钟"), Battery("电量")
}

enum class Direction { Both, Down, Up }

data class Tile(
    val kind: TileKind,
    val x: Int,
    val y: Int,
    val w: Int = 1,
    val h: Int = 1,
    val direction: Direction = Direction.Both,
    val provider: String? = null,
    val accountId: String? = null,
    val window: String? = null
)

data class BoardLayout(
    val template: BoardTemplate = BoardTemplate.Overview,
    val columns: Int = 0,
    val rows: Int = 0,
    val tiles: List<Tile> = emptyList()
) {
    fun fits(tile: Tile, except: Int = -1): Boolean {
        if (tile.w !in 1..columns || tile.h !in 1..rows ||
            tile.x !in 0..columns - tile.w || tile.y !in 0..rows - tile.h
        ) return false
        return tiles.indices.none { index ->
            val other = tiles[index]
            index != except && tile.x < other.x + other.w && other.x < tile.x + tile.w &&
                tile.y < other.y + other.h && other.y < tile.y + tile.h
        }
    }

    fun add(kind: TileKind): BoardLayout? {
        val added = place(Tile(kind, 0, 0)) ?: return null
        return copy(template = BoardTemplate.Custom, tiles = tiles + added)
    }

    private fun place(tile: Tile): Tile? {
        if (fits(tile)) return tile
        for (y in 0..rows - tile.h) {
            for (x in 0..columns - tile.w) {
                val candidate = tile.copy(x = x, y = y)
                if (fits(candidate)) return candidate
            }
        }
        return null
    }

    fun arrange(columns: Int, rows: Int, showAi: Boolean): BoardLayout? {
        if (columns <= 0 || rows <= 0) return null
        val target = BoardLayout(BoardTemplate.Custom, columns, rows)
        if (template != BoardTemplate.Custom) return target.startFrom(template, showAi)
        if (columns == this.columns && rows == this.rows) return this

        // Keep tiles in place first. Reserve one cell for each remaining tile before allowing larger spans.
        var spare = columns.toLong() * rows - tiles.size
        if (spare < 0) return null
        var grid = target
        val result = tiles.toMutableList()
        for (index in tiles.indices.sortedByDescending { target.fits(tiles[it]) }) {
            val tile = tiles[index]
            val sized = tile.copy(w = minOf(tile.w, columns), h = minOf(tile.h, rows))
            val full = if (sized.w.toLong() * sized.h - 1 <= spare) grid.place(sized) else null
            val placed = full ?: grid.place(tile.copy(w = 1, h = 1)) ?: return null
            spare -= placed.w.toLong() * placed.h - 1
            grid = grid.copy(tiles = grid.tiles + placed)
            result[index] = placed
        }
        return target.copy(tiles = result)
    }

    private fun startFrom(template: BoardTemplate, showAi: Boolean): BoardLayout {
        val system = listOf(TileKind.Cpu, TileKind.Memory, TileKind.Network)
        val usage = listOf(TileKind.Quota, TileKind.Tokens, TileKind.Calls)
        val both = template == BoardTemplate.Overview && showAi
        val kinds = when {
            both -> system + usage
            template == BoardTemplate.Usage -> usage
            else -> system
        }
        val editRows = maxOf(rows, (kinds.size - 1) / columns + 1)
        // Keep one column open for additions when the two groups can be arranged vertically.
        val used = (columns - 1).coerceAtLeast(if (both) 2 else 1)
        val left = if (both) (used + 1) / 2 else used
        return copy(rows = editRows, tiles = kinds.mapIndexed { index, kind ->
            when {
                editRows < system.size || columns == 1 -> Tile(kind, index % columns, index / columns)
                index < system.size -> Tile(kind, 0, index, left)
                else -> Tile(kind, left, index - system.size, used - left)
            }
        })
    }

    private fun validate() {
        if (template != BoardTemplate.Custom) {
            require(columns == 0 && rows == 0 && tiles.isEmpty()) { "Unexpected grid on board template" }
            return
        }
        require(columns > 0 && rows > 0 && tiles.isNotEmpty()) { "Empty custom board" }
        tiles.forEachIndexed { index, tile ->
            require(fits(tile, index)) { "Out-of-bounds or overlapping tile at index $index" }
            require(tile.kind == TileKind.Network || tile.direction == Direction.Both) { "Unexpected network direction" }
            if (tile.provider != null) {
                require(tile.provider.isNotBlank() &&
                    (tile.kind == TileKind.Quota || tile.kind == TileKind.Tokens || tile.kind == TileKind.Calls)
                ) { "Invalid tile provider" }
            }
            if (tile.accountId != null) {
                require(tile.kind == TileKind.Quota && tile.provider != null && accountId.matches(tile.accountId)) {
                    "Invalid tile subscription"
                }
            }
            if (tile.window != null) {
                require(tile.accountId != null && tile.window.isNotBlank()) { "Invalid quota window" }
            }
        }
    }

    fun encode(): String {
        validate()
        val items = JSONArray()
        for (tile in tiles) {
            items.put(
                JSONObject()
                    .put("kind", tile.kind.name)
                    .put("x", tile.x).put("y", tile.y)
                    .put("w", tile.w).put("h", tile.h)
                    .put("direction", tile.direction.name)
                    .put("provider", tile.provider ?: JSONObject.NULL)
                    .put("accountId", tile.accountId ?: JSONObject.NULL)
                    .put("window", tile.window ?: JSONObject.NULL)
            )
        }
        return JSONObject().put("template", template.name)
            .put("columns", columns).put("rows", rows).put("tiles", items).toString()
    }

    companion object {
        private val accountId = Regex("[0-9a-f]{16}")

        fun decode(value: String): BoardLayout {
            val board = JSONObject(value)
            val items = board.getJSONArray("tiles")
            val tiles = List(items.length()) { index ->
                val item = items.getJSONObject(index)
                Tile(
                    kind = TileKind.valueOf(item.getString("kind")),
                    x = item.integer("x"), y = item.integer("y"),
                    w = item.integer("w"), h = item.integer("h"),
                    direction = Direction.valueOf(item.getString("direction")),
                    provider = item.optionalText("provider"),
                    accountId = item.optionalText("accountId"),
                    window = item.optionalText("window")
                )
            }
            return BoardLayout(
                BoardTemplate.valueOf(board.getString("template")), board.integer("columns"), board.integer("rows"), tiles
            ).also { it.validate() }
        }

        private fun JSONObject.integer(key: String): Int =
            get(key) as? Int ?: throw JSONException("Expected integer: $key")

        private fun JSONObject.optionalText(key: String): String? = when (val value = get(key)) {
            JSONObject.NULL -> null
            is String -> value
            else -> throw JSONException("Expected text or null: $key")
        }
    }
}
