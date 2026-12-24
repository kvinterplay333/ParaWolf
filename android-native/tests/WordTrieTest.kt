package com.parawolf.app
import org.junit.Test
import org.junit.Assert.*

class WordTrieTest {
    @Test fun bendsAndNoCellReuse() {
        val grid=arrayOf("КОХ".toCharArray(),"АТР".toCharArray(),"МНЕ".toCharArray())
        val words=sequenceOf("КОТ","КОКО","ХРЕ","кот","К-О-Т")
        val bent=WordTrie.search(grid,words,true,3)
        val found=bent.hits.associateBy { it.word }
        assertArrayEquals(intArrayOf(0,1,4),found["КОТ"]!!.path)
        assertFalse(found.containsKey("КОКО"))
        assertTrue(found.containsKey("ХРЕ"))
        assertFalse(WordTrie.search(grid,words,false).hits.any{it.word=="КОТ"})
    }
    @Test fun largeDictionaryAndLimit() {
        val grid=arrayOf("КОТДОМ".toCharArray(),"АРЕКАС".toCharArray(),"ЛИСАТЬ".toCharArray(),"МОРЕНО".toCharArray(),"СОНДУБ".toCharArray())
        val huge=(0 until 200000).asSequence().map { n ->
            var v=n; buildString { repeat(6) { append(('А'.code+v%32).toChar()); v/=32 } }
        } + sequenceOf("КОТ","ДОМ","РЕКА","ЛИСА","МОРЕ","СОН","ДУБ")
        val result=WordTrie.search(grid,huge,false)
        assertTrue(result.hits.map{it.word}.containsAll(listOf("КОТ","ДОМ","РЕКА","ЛИСА","МОРЕ","СОН","ДУБ")))
        assertTrue(WordTrie.search(grid,sequenceOf("КОТ"),true,visitLimit=1).limited)
    }
}
