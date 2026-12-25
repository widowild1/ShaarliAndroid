package com.straangli.shaarli.data

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliPaginatorTest {
    @Test
    fun collectsPagesUntilExplicitShortPage(): Unit = runBlocking {
        val result = collectAllPages(
            pageSize = 2,
            keySelector = { it.toString() },
            fetchPage = { offset, limit ->
                val values = listOf(1, 2, 3)
                ShaarliPage(values.drop(offset).take(limit))
            }
        )

        assertEquals(listOf(1, 2, 3), result.items)
    }

    @Test
    fun pageFailureDoesNotProducePartialSuccess(): Unit = runBlocking {
        val result = runCatching {
            collectAllPages(
                pageSize = 2,
                keySelector = { it.toString() },
                fetchPage = { offset, limit ->
                    if (offset == 0) ShaarliPage(listOf(1, 2))
                    else throw IOException("page unavailable")
                }
            )
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }

    @Test(expected = IllegalStateException::class)
    fun duplicatePageWithoutProgressIsRejected(): Unit = runBlocking {
        collectAllPages(
            pageSize = 2,
            keySelector = { it.toString() },
            fetchPage = { _, _ -> ShaarliPage(listOf(1, 2)) }
        )
    }
}
