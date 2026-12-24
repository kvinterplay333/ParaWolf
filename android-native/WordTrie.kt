package com.parawolf.app

import java.util.Locale
import kotlin.math.min

/** Compact sibling-linked trie: no per-node maps or dictionary-sized Intent extras. */
object WordTrie {
    const val MAX_WORD = 40
    const val MAX_RESULTS = 5000
    data class Hit(val word: String, val path: IntArray)
    data class Search(val hits: List<Hit>, val dictionarySize: Int, val limited: Boolean, val visits: Int)

    fun normalize(raw: String): String? {
        val word = raw.trim().trimStart('\uFEFF').uppercase(Locale.ROOT).replace('Ё','Е')
        return word.takeIf { it.length in 2..MAX_WORD && it.all { c -> c in 'А'..'Я' || c in 'A'..'Z' } }
    }

    private class Trie {
        var first = IntArray(4096)
        var next = IntArray(4096)
        var chars = CharArray(4096)
        var terminal = BooleanArray(4096)
        var nodes = 1
        var words = 0
        fun child(n: Int, c: Char): Int {
            var i = first[n]
            while (i != 0 && chars[i] != c) i = next[i]
            return i
        }
        fun add(s: String) {
            var n = 0
            for (c in s) {
                var i = child(n,c)
                if (i == 0) {
                    if (nodes == first.size) {
                        val cap = first.size * 2
                        first = first.copyOf(cap); next = next.copyOf(cap)
                        chars = chars.copyOf(cap); terminal = terminal.copyOf(cap)
                    }
                    i = nodes++; chars[i] = c; next[i] = first[n]; first[n] = i
                }
                n = i
            }
            if (!terminal[n]) { terminal[n] = true; words++ }
        }
    }

    fun search(grid: Array<CharArray>, dictionary: Sequence<String>, turns: Boolean, minLength: Int = 3,
               visitLimit: Int = 3_000_000, maxMillis: Long = 5000L): Search {
        require(grid.isNotEmpty() && grid[0].isNotEmpty() && grid.all { it.size == grid[0].size })
        val h = grid.size; val w = grid[0].size; val size = h*w
        val flat = CharArray(size) { grid[it/w][it%w] }
        val allowed = flat.toHashSet()
        val trie = Trie()
        for (raw in dictionary) {
            val word = normalize(raw) ?: continue
            if (word.length < minLength || word.length > size || word.any { it !in allowed }) continue
            trie.add(word)
        }
        val dictionarySize = trie.words
        val found = LinkedHashMap<String, Hit>()
        val path = IntArray(min(MAX_WORD,size))
        val used = BooleanArray(size)
        val directions = if(turns) arrayOf(-1 to 0,1 to 0,0 to -1,0 to 1)
            else arrayOf(-1 to -1,-1 to 0,-1 to 1,0 to -1,0 to 1,1 to -1,1 to 0,1 to 1)
        val neighbors = Array(size) { pos ->
            directions.mapNotNull { (dy,dx) ->
                val y=pos/w+dy; val x=pos%w+dx
                if(y in 0 until h && x in 0 until w) y*w+x else null
            }.toIntArray()
        }
        val deadline = System.nanoTime() + maxMillis * 1_000_000
        var visits=0
        var limited=false
        fun exhausted(): Boolean {
            if (visits >= visitLimit || found.size >= MAX_RESULTS || (visits and 1023 == 0 && System.nanoTime() > deadline)) limited=true
            return limited
        }
        fun record(node: Int, length: Int) {
            if (!trie.terminal[node]) return
            val word = String(CharArray(length) { flat[path[it]] })
            if (!found.containsKey(word)) found[word] = Hit(word,path.copyOf(length))
        }
        fun walk(pos: Int, node: Int, depth: Int) {
            if (exhausted()) return
            visits++
            path[depth] = pos; used[pos] = true
            record(node,depth+1)
            if (depth+1 < path.size && trie.first[node] != 0) {
                for (other in neighbors[pos]) {
                    if (used[other]) continue
                    val child = trie.child(node,flat[other])
                    if (child != 0) walk(other,child,depth+1)
                    if (limited) break
                }
            }
            used[pos] = false
        }
        outer@ for(pos in flat.indices) {
            if (exhausted()) break
            val node = trie.child(0,flat[pos])
            if (node == 0) continue
            if (turns) walk(pos,node,0)
            else for ((dy,dx) in directions) {
                var current=node
                for (i in path.indices) {
                    val y=pos/w+dy*i; val x=pos%w+dx*i
                    if(y !in 0 until h || x !in 0 until w || exhausted()) break
                    val at=y*w+x
                    if(i>0) current=trie.child(current,flat[at])
                    if(current==0) break
                    path[i]=at; visits++; record(current,i+1)
                }
                if(limited)break@outer
            }
        }
        return Search(found.values.sortedWith(compareByDescending<Hit>{it.word.length}.thenBy{it.word}),dictionarySize,limited,visits)
    }
}
