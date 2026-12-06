package id.vern.antigravity.util

import android.content.Context
import id.vern.antigravity.executor.EngineExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Executes Python code cells in `.ipynb` notebooks via the local Linux userspace
 * Python runtime and writes execution outputs + execution counts back into notebook JSON.
 */
object NotebookCellRunner {

    suspend fun runCell(
        context: Context,
        notebookJson: String,
        cellIndex: Int,
        workingDir: File?
    ): Pair<String, String?> = withContext(Dispatchers.IO) {
        runCellsSubset(context, notebookJson, listOf(cellIndex), workingDir)
    }

    suspend fun runAllCells(
        context: Context,
        notebookJson: String,
        workingDir: File?
    ): Pair<String, String?> = withContext(Dispatchers.IO) {
        val root = runCatching { JSONObject(notebookJson) }.getOrNull()
            ?: return@withContext Pair(notebookJson, "Invalid notebook JSON")
        val cells = root.optJSONArray("cells") ?: return@withContext Pair(notebookJson, null)
        val indices = (0 until cells.length()).filter { idx ->
            cells.optJSONObject(idx)?.optString("cell_type") == "code"
        }
        runCellsSubset(context, notebookJson, indices, workingDir)
    }

    private suspend fun runCellsSubset(
        context: Context,
        notebookJson: String,
        targetIndices: List<Int>,
        workingDir: File?
    ): Pair<String, String?> {
        if (targetIndices.isEmpty()) return Pair(notebookJson, null)
        val root = runCatching { JSONObject(notebookJson) }.getOrNull()
            ?: return Pair(notebookJson, "Invalid notebook JSON")
        val cells = root.optJSONArray("cells") ?: return Pair(notebookJson, "No cells found")

        // When running a single cell, execute prior cells cleanly or run target directly in shared state?
        // Running target cell(s) inside a temporary runner script that emits structured per-cell JSON keeps it fast & faithful.
        val runnerFile = File(context.cacheDir, "nb_runner_${System.nanoTime()}.py")
        val nbCopyFile = File(context.cacheDir, "nb_input_${System.nanoTime()}.json")
        return try {
            val payload = JSONObject().apply {
                put("cells", cells)
                put("targets", JSONArray(targetIndices))
            }
            nbCopyFile.writeText(payload.toString(), Charsets.UTF_8)

            val pyScript = """
import io, json, sys, traceback, contextlib

with open(${JSONObject.quote(nbCopyFile.absolutePath)}, "r", encoding="utf-8") as f:
    data = json.load(f)

cells = data.get("cells", [])
targets = set(data.get("targets", []))
ns = {"__name__": "__main__"}
results = {}

for idx, cell in enumerate(cells):
    if cell.get("cell_type") != "code":
        continue
    if idx not in targets:
        continue
    src = cell.get("source", "")
    if isinstance(src, list):
        src = "".join(src)
    buf_out = io.StringIO()
    buf_err = io.StringIO()
    outputs = []
    try:
        compiled = compile(src, f"<cell-{idx}>", "exec")
        with contextlib.redirect_stdout(buf_out), contextlib.redirect_stderr(buf_err):
            exec(compiled, ns)
    except Exception as exc:
        outputs.append({
            "output_type": "error",
            "ename": type(exc).__name__,
            "evalue": str(exc),
            "traceback": traceback.format_exc().splitlines()
        })
    out_txt = buf_out.getvalue()
    err_txt = buf_err.getvalue()
    if out_txt:
        outputs.insert(0, {"output_type": "stream", "name": "stdout", "text": out_txt.splitlines(True)})
    if err_txt:
        outputs.append({"output_type": "stream", "name": "stderr", "text": err_txt.splitlines(True)})
    results[str(idx)] = outputs

print("__NB_RESULT__" + json.dumps(results))
            """.trimIndent()
            runnerFile.writeText(pyScript, Charsets.UTF_8)

            val stdoutLines = mutableListOf<String>()
            val stderrLines = mutableListOf<String>()
            val exit = EngineExecutor.executeCommand(
                context = context,
                command = "python3 '${runnerFile.absolutePath}'",
                workingDir = workingDir
            ) { line, isErr ->
                if (isErr) stderrLines.add(line) else stdoutLines.add(line)
            }

            val markerLine = stdoutLines.lastOrNull { it.startsWith("__NB_RESULT__") }
            if (markerLine == null) {
                val errMsg = stderrLines.joinToString("\n").ifBlank {
                    stdoutLines.joinToString("\n").ifBlank { "python3 exited with code $exit" }
                }
                return Pair(notebookJson, errMsg)
            }

            val resultMap = JSONObject(markerLine.removePrefix("__NB_RESULT__"))
            var nextCount = maxExecutionCount(cells) + 1
            for (idx in targetIndices) {
                val cell = cells.optJSONObject(idx) ?: continue
                val outs = resultMap.optJSONArray(idx.toString()) ?: JSONArray()
                cell.put("outputs", outs)
                cell.put("execution_count", nextCount++)
            }
            Pair(root.toString(2), null)
        } catch (e: Exception) {
            Pair(notebookJson, e.message ?: "Notebook execution error")
        } finally {
            runCatching { runnerFile.delete() }
            runCatching { nbCopyFile.delete() }
        }
    }

    private fun maxExecutionCount(cells: JSONArray): Int {
        var max = 0
        for (i in 0 until cells.length()) {
            val count = cells.optJSONObject(i)?.optInt("execution_count", 0) ?: 0
            if (count > max) max = count
        }
        return max
    }
}
