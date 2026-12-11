package com.nadi2.client.buildlogic.openapi

import groovy.json.JsonSlurper
import java.io.File

/**
 * Generates Kotlin models and a Ktor client from the App API's OpenAPI 3.1 description.
 *
 * The description is written by the server's own tooling and keeps every schema inline, so this
 * generator names classes after where they appear: the response of `spaces.list` is
 * `SpacesListResponse`, its `current` object is `SpacesListResponse.Current`, and so on.
 *
 * Mapping rules, kept deliberately small:
 * - an object with properties becomes a `@Serializable data class`, optional and nullable fields
 *   become nullable with a `null` default
 * - `anyOf`/`oneOf` with `null` makes the other branch nullable; unions of several object shapes
 *   (such as message blocks) stay `JsonElement` until a screen needs them typed
 * - `enum` and `const` stay `String`, so a value the server adds later never fails to decode
 * - `integer` is `Long`, `number` is `Double`, free-form objects are `JsonObject`
 * - `text/event-stream` operations return the `data` of their `message` events, one connection
 *   per call; reconnecting is up to the hand-written live-update code
 *
 * The output is deterministic, so the same description always gives the same files.
 */
class AppApiGenerator(specFile: File, private val packageName: String) {
    @Suppress("UNCHECKED_CAST")
    private val spec: Map<String, Any?> = JsonSlurper().parse(specFile) as Map<String, Any?>

    private val topLevelNames = mutableSetOf<String>()

    /** Writes every generated file into [outputDir] under the package directory. */
    fun writeTo(outputDir: File) {
        val dir = File(outputDir, packageName.replace('.', '/'))
        dir.mkdirs()
        val operations = operations()
        val componentFile = componentSchemas()
        if (componentFile != null) File(dir, "Components.kt").writeText(componentFile)
        for (op in operations) {
            File(dir, "${op.baseName}.kt").writeText(renderModelFile(op))
        }
        File(dir, "Nadi2AppApi.kt").writeText(renderClient(operations))
    }

    // ---------------------------------------------------------------------------------------
    // Operations

    private class Param(
        val name: String,
        val kotlinName: String,
        val location: String,
        val required: Boolean,
        val type: TypeRef,
        val objectClass: KotlinClass?,
        val description: String?,
    )

    private class Operation(
        val operationId: String,
        val baseName: String,
        val method: String,
        val path: String,
        val summary: String?,
        val params: List<Param>,
        val body: TypeRef?,
        val response: TypeRef,
        val isEventStream: Boolean,
        val classes: List<KotlinClass>,
    )

    @Suppress("UNCHECKED_CAST")
    private fun operations(): List<Operation> {
        val paths = spec["paths"] as Map<String, Map<String, Any?>>
        val result = mutableListOf<Operation>()
        for ((path, methods) in paths.toSortedMap()) {
            for ((method, raw) in methods.toSortedMap()) {
                if (method !in setOf("get", "post", "put", "patch", "delete")) continue
                val op = raw as Map<String, Any?>
                // A route with no 200 answer, such as the sign-in redirect, is opened in a
                // browser rather than called, so it gets no function.
                if ((op["responses"] as Map<String, Any?>)["200"] == null) continue
                // A route that sends or answers raw bytes, such as a file upload or download, is
                // called by hand, since its body is not JSON.
                if (!isJsonRoute(op)) continue
                val operationId = op["operationId"] as String
                val baseName = pascalCase(operationId)
                val classes = mutableListOf<KotlinClass>()

                val params = (op["parameters"] as List<Map<String, Any?>>? ?: emptyList())
                    .map { deref(it) }
                    .filter { it["in"] == "path" || it["in"] == "query" }
                    .map { p ->
                        val name = p["name"] as String
                        val schema = p["schema"] as Map<String, Any?>
                        val hint = baseName + pascalCase(name)
                        val type = resolve(schema, hint, null, classes)
                        val objectClass = classes.firstOrNull { it.name == type.kotlin }
                        Param(
                            name = name,
                            kotlinName = kotlinIdentifier(name),
                            location = p["in"] as String,
                            required = p["required"] == true,
                            type = type,
                            objectClass = objectClass,
                            description = p["description"] as String?,
                        )
                    }

                val body = (op["requestBody"] as Map<String, Any?>?)?.let { rb ->
                    val content = rb["content"] as Map<String, Map<String, Any?>>
                    val schema = content["application/json"]?.get("schema") as Map<String, Any?>?
                        ?: error("$operationId: only JSON request bodies are supported")
                    resolve(schema, "${baseName}Request", null, classes)
                }

                val ok = (op["responses"] as Map<String, Any?>)["200"] as Map<String, Any?>
                val content = ok["content"] as Map<String, Map<String, Any?>>? ?: emptyMap()
                val isEventStream = "text/event-stream" in content
                val response = if (isEventStream) {
                    val schema = content.getValue("text/event-stream")["schema"] as Map<String, Any?>
                    val variants = (schema["oneOf"] ?: schema["anyOf"]) as List<Map<String, Any?>>
                    val message = variants.first { v ->
                        ((v["properties"] as Map<String, Any?>?)?.get("event") as Map<String, Any?>?)
                            ?.get("const") == "message"
                    }
                    val data = (message["properties"] as Map<String, Any?>)["data"] as Map<String, Any?>
                    resolve(data, "${baseName}Event", null, classes)
                } else {
                    val schema = content["application/json"]?.get("schema") as Map<String, Any?>?
                    if (schema == null) TypeRef.JSON_ELEMENT else {
                        val isArray = deref(schema)["type"] == "array"
                        resolve(schema, if (isArray) baseName else "${baseName}Response", null, classes)
                    }
                }

                result += Operation(
                    operationId = operationId,
                    baseName = baseName,
                    method = method.uppercase(),
                    path = path,
                    summary = (op["summary"] ?: op["description"]) as String?,
                    params = params,
                    body = body,
                    response = response,
                    isEventStream = isEventStream,
                    classes = classes,
                )
            }
        }
        return result
    }

    /** True when the request body (if any) is JSON and the 200 answer is JSON, an event stream, or empty. */
    @Suppress("UNCHECKED_CAST")
    private fun isJsonRoute(op: Map<String, Any?>): Boolean {
        val request = (op["requestBody"] as Map<String, Any?>?)?.get("content") as Map<String, Any?>?
        if (request != null && "application/json" !in request) return false
        val ok = (op["responses"] as Map<String, Any?>)["200"] as Map<String, Any?>
        val answer = ok["content"] as Map<String, Any?>? ?: return true
        return answer.isEmpty() || "application/json" in answer || "text/event-stream" in answer
    }

    @Suppress("UNCHECKED_CAST")
    private fun componentSchemas(): String? {
        val schemas = (spec["components"] as Map<String, Any?>?)?.get("schemas") as Map<String, Any?>?
            ?: return null
        val classes = mutableListOf<KotlinClass>()
        for ((name, schema) in schemas.toSortedMap()) {
            resolve(schema as Map<String, Any?>, componentClassName(name), null, classes)
        }
        return renderFile(classes)
    }

    // ---------------------------------------------------------------------------------------
    // Schema resolution

    @Suppress("UNCHECKED_CAST")
    private fun deref(schema: Map<String, Any?>): Map<String, Any?> {
        val ref = schema["\$ref"] as String? ?: return schema
        val parts = ref.removePrefix("#/").split('/')
        var node: Any? = spec
        for (part in parts) node = (node as Map<String, Any?>)[part]
        return deref(node as Map<String, Any?>)
    }

    private fun componentRef(schema: Map<String, Any?>): String? {
        val ref = schema["\$ref"] as String? ?: return null
        val prefix = "#/components/schemas/"
        return if (ref.startsWith(prefix)) componentClassName(ref.removePrefix(prefix)) else null
    }

    /** Component names that would shadow Kotlin's own types get an `Api` prefix. */
    private fun componentClassName(name: String): String {
        val base = pascalCase(name)
        return if (base in SHADOWED_NAMES) "Api$base" else base
    }

    @Suppress("UNCHECKED_CAST")
    private fun resolve(
        schema0: Map<String, Any?>,
        hint: String,
        owner: KotlinClass?,
        topLevel: MutableList<KotlinClass>,
    ): TypeRef {
        componentRef(schema0)?.let { return TypeRef(it, false, "$it.serializer()") }
        val schema = deref(schema0)

        val union = (schema["anyOf"] ?: schema["oneOf"]) as List<Map<String, Any?>>?
        if (union != null) {
            val nonNull = union.filter { deref(it)["type"] != "null" }
            val hasNull = nonNull.size < union.size
            if (nonNull.size == 1) {
                val inner = resolve(nonNull[0], hint, owner, topLevel)
                return inner.copy(nullable = inner.nullable || hasNull)
            }
            if (nonNull.isNotEmpty() && nonNull.all { isStringLike(deref(it)) }) {
                return TypeRef.STRING.copy(nullable = hasNull)
            }
            return TypeRef.JSON_ELEMENT.copy(nullable = hasNull)
        }

        val allOf = schema["allOf"] as List<Map<String, Any?>>?
        if (allOf != null) {
            val parts = allOf.map { deref(it) }
            if (parts.size == 1) return resolve(parts[0], hint, owner, topLevel)
            if (parts.all { it["type"] == "object" && it["properties"] != null }) {
                val merged = mapOf(
                    "type" to "object",
                    "properties" to parts.fold(linkedMapOf<String, Any?>()) { acc, p ->
                        acc.apply { putAll(p["properties"] as Map<String, Any?>) }
                    },
                    "required" to parts.flatMap { (it["required"] as List<String>?) ?: emptyList() }.distinct(),
                )
                return resolve(merged, hint, owner, topLevel)
            }
            return TypeRef.JSON_ELEMENT
        }

        val type = schema["type"]
        if (type is List<*>) {
            val nonNull = type.filter { it != "null" }
            if (nonNull.size == 1) {
                val inner = resolve(schema + ("type" to nonNull[0]), hint, owner, topLevel)
                return inner.copy(nullable = inner.nullable || "null" in type)
            }
            return TypeRef.JSON_ELEMENT.copy(nullable = "null" in type)
        }

        return when (type) {
            "string" -> TypeRef.STRING
            "integer" -> TypeRef.LONG
            "number" -> TypeRef.DOUBLE
            "boolean" -> TypeRef.BOOLEAN
            "null" -> TypeRef.JSON_ELEMENT.copy(nullable = true)
            "array" -> {
                val items = schema["items"] as Map<String, Any?>?
                val item = if (items == null) TypeRef.JSON_ELEMENT else resolve(items, itemHint(hint), owner, topLevel)
                TypeRef("List<${item.render()}>", false, "ListSerializer(${item.serializerExpr()})")
            }
            "object" -> objectType(schema, hint, owner, topLevel)
            null -> when {
                schema["const"] is Boolean -> TypeRef.BOOLEAN
                schema["const"] is Number -> TypeRef.DOUBLE
                schema["const"] is String || schema["enum"] != null -> TypeRef.STRING
                schema["properties"] != null -> objectType(schema, hint, owner, topLevel)
                else -> TypeRef.JSON_ELEMENT
            }
            else -> TypeRef.JSON_ELEMENT
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun objectType(
        schema: Map<String, Any?>,
        hint: String,
        owner: KotlinClass?,
        topLevel: MutableList<KotlinClass>,
    ): TypeRef {
        val properties = schema["properties"] as Map<String, Map<String, Any?>>?
        if (properties.isNullOrEmpty()) return TypeRef.JSON_OBJECT

        val name = uniqueClassName(hint, owner, topLevel)
        val cls = KotlinClass(name, owner, schema["description"] as String?)
        if (owner == null) topLevel += cls else owner.nested += cls

        val required = (schema["required"] as List<String>?)?.toSet() ?: emptySet()
        val usedNames = mutableSetOf<String>()
        for ((jsonName, propSchema) in properties) {
            val baseName = kotlinIdentifier(jsonName)
            var kotlinName = baseName
            var n = 2
            while (!usedNames.add(kotlinName)) kotlinName = "$baseName${n++}"
            val type = resolve(propSchema, pascalCase(jsonName), cls, topLevel)
            val resolved = deref(propSchema)
            cls.properties += Property(
                jsonName = jsonName,
                kotlinName = kotlinName,
                type = if (jsonName in required) type else type.copy(nullable = true),
                description = propertyDoc(resolved),
            )
        }
        return TypeRef(cls.qualifiedName, false, "${cls.qualifiedName}.serializer()")
    }

    private fun uniqueClassName(hint: String, owner: KotlinClass?, topLevel: List<KotlinClass>): String {
        val base = hint.ifEmpty { "Value" }.let { if (it in SHADOWED_NAMES) "${it}Value" else it }
        val taken: Set<String> = if (owner == null) {
            topLevelNames
        } else {
            owner.nested.map { it.name }.toSet() + generateSequence(owner) { it.parent }.map { it.name }
        }
        var candidate = base
        var n = 2
        while (candidate in taken) candidate = "$base${n++}"
        if (owner == null) topLevelNames += candidate
        return candidate
    }

    private fun itemHint(hint: String): String = "${hint}Item"

    @Suppress("UNCHECKED_CAST")
    private fun isStringLike(schema: Map<String, Any?>): Boolean =
        schema["type"] == "string" || schema["const"] is String ||
            (schema["enum"] as List<Any?>?)?.all { it is String } == true

    @Suppress("UNCHECKED_CAST")
    private fun propertyDoc(schema: Map<String, Any?>): String? {
        val parts = mutableListOf<String>()
        (schema["description"] as String?)?.let { parts += it }
        val enumValues = (schema["enum"] as List<Any?>?)
            ?: ((schema["anyOf"] as List<Map<String, Any?>>?)
                ?.mapNotNull { (deref(it)["enum"] as List<Any?>?) }?.flatten()?.takeIf { it.isNotEmpty() })
        if (enumValues != null) parts += "One of: " + enumValues.joinToString(", ") { "`$it`" } + "."
        schema["const"]?.let { parts += "Always `$it`." }
        return parts.joinToString(" ").ifEmpty { null }
    }

    // ---------------------------------------------------------------------------------------
    // Rendering

    private fun header(imports: List<String>): String = buildString {
        appendLine("// Generated from shared/api/openapi/app-api.json by the generateAppApi task. Do not edit.")
        appendLine("@file:Suppress(\"RedundantVisibilityModifier\", \"unused\", \"ktlint\")")
        appendLine()
        appendLine("package $packageName")
        appendLine()
        imports.forEach { appendLine("import $it") }
        if (imports.isNotEmpty()) appendLine()
    }

    private fun renderModelFile(op: Operation): String = renderFile(op.classes)

    private fun renderFile(classes: List<KotlinClass>): String = buildString {
        append(
            header(
                listOf(
                    "kotlinx.serialization.SerialName",
                    "kotlinx.serialization.Serializable",
                    "kotlinx.serialization.json.JsonElement",
                    "kotlinx.serialization.json.JsonObject",
                ),
            ),
        )
        classes.forEachIndexed { i, cls ->
            if (i > 0) appendLine()
            renderClass(cls, 0)
        }
    }

    private fun StringBuilder.renderClass(cls: KotlinClass, depth: Int) {
        val indent = "    ".repeat(depth)
        cls.description?.let { appendKDoc(it, indent) }
        appendLine("$indent@Serializable")
        appendLine("${indent}public data class ${cls.name}(")
        for (p in cls.properties) {
            p.description?.let { appendKDoc(it, "$indent    ") }
            if (p.kotlinName.trim('`') != p.jsonName) appendLine("$indent    @SerialName(${kotlinString(p.jsonName)})")
            val default = if (p.type.nullable) " = null" else ""
            appendLine("$indent    public val ${p.kotlinName}: ${p.type.render()}$default,")
        }
        if (cls.nested.isEmpty()) {
            appendLine("$indent)")
        } else {
            appendLine("$indent) {")
            cls.nested.forEachIndexed { i, nested ->
                if (i > 0) appendLine()
                renderClass(nested, depth + 1)
            }
            appendLine("$indent}")
        }
    }

    private fun StringBuilder.appendKDoc(text: String, indent: String) {
        val clean = text.replace("*/", "*&#47;").trim()
        val lines = clean.lines()
        if (lines.size == 1) {
            appendLine("$indent/** ${lines[0]} */")
        } else {
            appendLine("$indent/**")
            lines.forEach { appendLine("$indent * $it".trimEnd()) }
            appendLine("$indent */")
        }
    }

    private fun renderClient(operations: List<Operation>): String = buildString {
        append(
            header(
                listOf(
                    "com.nadi2.client.api.AppApiTransport",
                    "com.nadi2.client.api.SseItem",
                    "com.nadi2.client.core.Nadi2Result",
                    "io.ktor.http.encodeURLPathPart",
                    "kotlinx.coroutines.flow.Flow",
                    "kotlinx.serialization.builtins.ListSerializer",
                    "kotlinx.serialization.builtins.nullable",
                    "kotlinx.serialization.builtins.serializer",
                    "kotlinx.serialization.json.JsonElement",
                    "kotlinx.serialization.json.JsonObject",
                ),
            ),
        )
        appendLine("/**")
        appendLine(" * The Nadi2 App API: one function per route in the OpenAPI description.")
        appendLine(" *")
        appendLine(" * Requests go through [transport], which adds the base URL, the session token, the client build")
        appendLine(" * header and the space header, and maps failures to [com.nadi2.client.core.Nadi2Error].")
        appendLine(" */")
        appendLine("public class Nadi2AppApi(private val transport: AppApiTransport) {")
        operations.forEachIndexed { i, op ->
            if (i > 0) appendLine()
            renderOperation(op)
        }
        appendLine("}")
    }

    private fun StringBuilder.renderOperation(op: Operation) {
        val doc = buildString {
            append("`${op.method} ${op.path}` (`${op.operationId}`).")
            op.summary?.let { append(" ").append(it) }
            if (op.isEventStream) {
                append("\n\nOne connection: emits [SseItem.Open] once the server accepts the request, then each event.")
                append(" The flow ends when the server ends the stream.")
            }
        }
        appendKDoc(doc, "    ")

        val args = mutableListOf<String>()
        val ordered = op.params.sortedBy { if (it.required) 0 else 1 }
        for (p in ordered) {
            val type = if (p.required) p.type.copy(nullable = p.type.nullable) else p.type.copy(nullable = true)
            val default = if (type.nullable) " = null" else ""
            args += "${p.kotlinName}: ${type.render()}$default"
        }
        if (op.body != null) args.add(0, "body: ${op.body.render()}")

        val returnType = if (op.isEventStream) "Flow<SseItem<${op.response.render()}>>" else "Nadi2Result<${op.response.render()}>"
        val fnName = camelCase(op.operationId)
        val suspendKw = if (op.isEventStream) "" else "suspend "
        appendLine("    public ${suspendKw}fun $fnName(${args.joinToString(", ")}): $returnType {")

        val pathExpr = PATH_PARAM.replace(op.path) { m ->
            val p = op.params.first { it.name == m.groupValues[1] }
            "\${${p.kotlinName}.encodeURLPathPart()}"
        }
        appendLine("        val path = \"$pathExpr\"")
        val queryEntries = op.params.filter { it.location == "query" }.flatMap { p ->
            val cls = p.objectClass
            if (cls != null) {
                // deepObject style: around[messageId]=...
                cls.properties.map { prop ->
                    "${kotlinString("${p.name}[${prop.jsonName}]")} to ${p.kotlinName}?.${prop.kotlinName}${asText(prop.type, true)}"
                }
            } else {
                listOf("${kotlinString(p.name)} to ${p.kotlinName}${asText(p.type, p.type.nullable || !p.required)}")
            }
        }
        appendLine("        val query: List<Pair<String, String?>> = listOf(${queryEntries.joinToString(", ")})")

        val serializer = op.response.serializerExpr()
        when {
            op.isEventStream ->
                appendLine("        return transport.events(path, query, $serializer)")
            op.method == "GET" ->
                appendLine("        return transport.get(path, query, $serializer)")
            else -> {
                val bodyArg = if (op.body != null) "body, ${op.body.serializerExpr()}" else "JsonObject(emptyMap()), JsonObject.serializer()"
                appendLine("        return transport.send(\"${op.method}\", path, query, $bodyArg, $serializer)")
            }
        }
        appendLine("    }")
    }

    /** How a query value becomes text: strings as they are, everything else with toString(). */
    private fun asText(type: TypeRef, nullable: Boolean): String = when {
        type.kotlin == "String" -> ""
        nullable -> "?.toString()"
        else -> ".toString()"
    }

    // ---------------------------------------------------------------------------------------
    // Names

    companion object {
        private val PATH_PARAM = Regex("\\{([^}]+)}")

        private val SHADOWED_NAMES = setOf(
            "Error", "Exception", "Any", "Unit", "String", "List", "Map", "Set", "Long", "Int", "Double",
            "Boolean", "Result", "Pair", "Nothing", "Number", "Array", "Char", "Function",
        )

        private val KOTLIN_KEYWORDS = setOf(
            "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface",
            "is", "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias",
            "typeof", "val", "var", "when", "while",
        )

        internal fun pascalCase(raw: String): String =
            raw.split(Regex("[^A-Za-z0-9]+"))
                .filter { it.isNotEmpty() }
                .joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
                .let { if (it.firstOrNull()?.isDigit() == true) "N$it" else it }

        internal fun camelCase(raw: String): String = pascalCase(raw).replaceFirstChar(Char::lowercaseChar)

        internal fun kotlinIdentifier(raw: String): String {
            val plain = Regex("[A-Za-z_][A-Za-z0-9_]*").matches(raw)
            val name = if (plain) raw else camelCase(raw).ifEmpty { "value" }
            return if (name in KOTLIN_KEYWORDS) "`$name`" else name
        }

        internal fun kotlinString(value: String): String =
            "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
    }
}

internal data class TypeRef(val kotlin: String, val nullable: Boolean, val serializer: String) {
    fun render(): String = if (nullable) "$kotlin?" else kotlin
    fun serializerExpr(): String = if (nullable) "$serializer.nullable" else serializer

    companion object {
        val STRING = TypeRef("String", false, "String.serializer()")
        val LONG = TypeRef("Long", false, "Long.serializer()")
        val DOUBLE = TypeRef("Double", false, "Double.serializer()")
        val BOOLEAN = TypeRef("Boolean", false, "Boolean.serializer()")
        val JSON_ELEMENT = TypeRef("JsonElement", false, "JsonElement.serializer()")
        val JSON_OBJECT = TypeRef("JsonObject", false, "JsonObject.serializer()")
    }
}

internal class KotlinClass(val name: String, val parent: KotlinClass?, val description: String?) {
    val properties = mutableListOf<Property>()
    val nested = mutableListOf<KotlinClass>()
    val qualifiedName: String
        get() = generateSequence(this) { it.parent }.toList().asReversed().joinToString(".") { it.name }
}

internal class Property(val jsonName: String, val kotlinName: String, val type: TypeRef, val description: String?)
