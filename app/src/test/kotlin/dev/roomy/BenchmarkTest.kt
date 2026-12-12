package dev.roomy

import org.junit.Assert.*
import org.junit.Test

class BenchmarkTest {
    @Test fun report() {
        val counts = Benchmark.Counts(40, 10, 9999, 3)
        val rows = Benchmark.order.mapIndexed { i,w ->
            Benchmark.Sample(w,if(i==0) 999 else i.toLong(),5,counts,0)
        }
        val text = Benchmark.report("test",rows)
        assertTrue("4 workers · 6 ms" in text)
        assertTrue("8 workers · 4 ms" in text)
        assertTrue("16 workers · 5 ms" in text)
        assertFalse("Counts changed" in text)
        assertEquals(10,text.lines().count { it.count { c -> c==',' }==8 && it.first().isDigit() })
        val changed = rows.dropLast(1) + rows.last().copy(counts=counts.copy(skipped=5),thermal=3)
        val warning = Benchmark.report("test",changed)
        assertTrue("Counts changed" in warning && "High thermal" in warning)
    }
}
