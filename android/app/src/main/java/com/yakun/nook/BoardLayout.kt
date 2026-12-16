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
    val base: BoardTemplate = BoardTemplate.Overview,
    val columns: Int = 0,
    val rows: Int = 0,
    val tiles: List<Tile> = emptyList()
) {
    // A saved grid keeps its original canvas (margins, column split and height).
    val template get() = if (columns == 0) base else BoardTemplate.Custom
    val split get() = if (base == BoardTemplate.Overview && columns >= 2) {
        ((columns * 3L + 2) / 5).toInt()
    } else null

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
        for (y in 0 until rows) {
            for (x in 0 until columns) {
                val tile = Tile(kind, x, y)
                if (fits(tile)) return copy(tiles = tiles + tile)
            }
        }
        return null
    }

    // Only templates adopt the current window's grid. A saved board owns its coordinates.
    fun arrange(columns: Int, rows: Int, showTotal: Boolean): BoardLayout {
        if (template == BoardTemplate.Custom) return this
        val third = rows / 3
        val board = BoardLayout(base, columns, third * 3)
        val left = board.split ?: columns
        return board.copy(tiles = buildList {
            if (base != BoardTemplate.Usage) {
                add(Tile(TileKind.Cpu, 0, 0, left, third))
                add(Tile(TileKind.Memory, 0, third, left, third))
                add(Tile(TileKind.Network, 0, third * 2, left, third))
            }
            if (base != BoardTemplate.System) {
                val x = board.split ?: 0
                val height = if (showTotal) third * 2 else board.rows
                add(Tile(TileKind.Quota, x, 0, columns - x, height))
                if (showTotal) add(Tile(TileKind.Tokens, x, height, columns - x, third))
            }
        })
    }

    private fun validate() {
        if (columns == 0) {
            require(base != BoardTemplate.Custom && rows == 0 && tiles.isEmpty()) { "Unexpected grid on board template" }
            return
        }
        require(columns > 0 && rows > 0 && tiles.isNotEmpty()) { "Empty custom board" }
        require(base != BoardTemplate.Overview || columns >= 2) { "Missing overview column" }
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
        return JSONObject().put("template", base.name)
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
