package org.kalasim.explore

import com.fasterxml.jackson.databind.JsonNode

/** Technology boundary; both implementations share the exact same component continuation logic. */
interface ExplorationBackend {
    fun start() {}
    fun fork(id: String, count: Int, time: String): Instruction
    fun finish(id: String, index: Int, value: JsonNode, startedMillis: Long): Nothing
    fun complete(summary: JsonNode)
}
