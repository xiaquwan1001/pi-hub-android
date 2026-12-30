package dev.pi.hub

import java.net.URLEncoder

/**
 * 契约端点路径拼装（PLAN protocol-ui-unify-r1 C-A1）。
 *
 * 路径模板来自生成物 [ProtocolGenerated.ENDPOINT_PATHS]（键 = 契约 endpoint id，值 = `:name` 占位符模板）。
 * 调用点只写 id 与参数，不再手抄 `/v1/...` 字面量：契约改路径或占位符 ⇒ 重生成后这里自动跟着变。
 *
 * 未知 id / 缺参 / 多余参数一律抛 [IllegalArgumentException]（消息带 id 或参数名）：拼错 id 或漏参
 * 必须在第一次单测/调用就炸，不能悄悄发出一个 404 路径。
 */
object ProtocolPaths {
    /** 契约 path 模板里的占位符：`:id` / `:runId` / `:uiId`（名字只含字母数字下划线）。 */
    private val PLACEHOLDER = Regex(":([A-Za-z][A-Za-z0-9_]*)")

    /**
     * 按契约端点 id 拼出具体路径（不含查询串：查询串由调用点显式拼在返回值后面）。
     *
     * 占位符值沿用 Api.kt 既有口径：`URLEncoder.encode(value, "UTF-8")`（原先手动编码的
     * `id`/`uiId` 与这里逐字一致；原先直插的会话 id 合法取值本身无需转义）。
     * 参数名必须与模板里的 `:name` 不多不少：缺参、多余参数、重复参数都按名字报错。
     */
    fun path(id: String, vararg params: Pair<String, String>): String {
        val template = ProtocolGenerated.ENDPOINT_PATHS[id]
            ?: throw IllegalArgumentException(Strings.t("protocolPaths.unknownId", "id" to id))
        val expected = PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toList()
        val values = LinkedHashMap<String, String>()
        for ((name, value) in params) {
            if (name !in expected) {
                throw IllegalArgumentException(Strings.t("protocolPaths.unknownParam", "id" to id, "name" to name, "template" to template))
            }
            if (values.put(name, value) != null) {
                throw IllegalArgumentException(Strings.t("protocolPaths.duplicateParam", "id" to id, "name" to name))
            }
        }
        val missing = expected.filter { it !in values }
        if (missing.isNotEmpty()) {
            throw IllegalArgumentException(Strings.t("protocolPaths.missingParams", "id" to id, "params" to missing.joinToString(", ") { ":$it" }))
        }
        return PLACEHOLDER.replace(template) { match ->
            URLEncoder.encode(values.getValue(match.groupValues[1]), "UTF-8")
        }
    }
}
