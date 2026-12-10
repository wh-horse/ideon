package app.ideon.core.format

/**
 * Embedded instructions included at the root of every `.ideon` (ICF 1.0) package
 * so AI agents can inspect, analyze, and safely modify Ideon projects offline.
 */
object AgentsMdTemplate {
    fun render(projectName: String, projectId: String): String = """
        # AGENTS.md — Ideon Canvas Format (ICF 1.0)

        Проект: **$projectName** (`$projectId`)

        Этот файл `.ideon` является самодостаточным открытым ZIP-контейнером (ICF 1.0) приложения **Ideon**.
        ИИ-агенты могут читать структуру графа, страницы узлов, скетчи и ассеты напрямую, без запуска Android-приложения.

        ## Структура контейнера

        - `manifest.json` — метаданные проекта, версия формата (`ICF 1.0`), маппинг директорий узлов и SHA-256 контрольные суммы.
        - `graph.json` — граф проекта: координаты/размеры узлов, группы и семантические связи (`NAVIGATION`, `DEPENDENCY`, `BELONGS_TO`, `IMPLEMENTATION`, `ALTERNATIVE`, `CUSTOM`).
        - `nodes/<dir>/node.json` — **основной источник истины (Block JSON AST)** для содержимого страницы каждого блока.
        - `nodes/<dir>/page.md` — автоматически генерируемое Markdown-представление `node.json` для удобного чтения.
        - `sketches/<sketchId>.json` — векторные и растровые слои встроенных мини-холстов (`Sketch`).
        - `assets/index.json` + бинарные файлы — дедуплицированные по SHA-256 изображения и ресурсы.
        - `previews/canvas.webp` — актуальное превью графа.
        - `state/editor.json` — сохранённое положение камеры, масштаб и последний открытый узел.

        ## Правила безопасного редактирования для ИИ-агентов

        1. **Сохраняйте постоянные ID (`id`).** Не меняйте `node_*`, `edge_*`, `grp_*`, `blk_*`, `sk_*` у существующих объектов — на них завязаны связи и ссылки.
        2. **Редактируйте `nodes/<dir>/node.json` (Block JSON)** при изменении содержимого страниц. Поддерживаемые типы блоков: `heading`, `paragraph`, `callout`, `checklist`, `bullet_list`, `numbered_list`, `code`, `table`, `image`, `sketch_embed`, `node_link`, `divider`.
        3. **При добавлении нового узла:**
           - сгенерируйте уникальный ID (`node_<12hex>`),
           - добавьте запись в `graph.json -> nodes`,
           - создайте `nodes/<dir>/node.json` (и при желании обновите `page.md`),
           - добавьте запись `nodeDirs` в `manifest.json` (или используйте имя папки, совпадающее с `id`).
        4. **При редактировании связей:** проверяйте, что `fromNodeId` и `toNodeId` существуют в `graph.json -> nodes`.
        5. **Контрольные суммы:** при модификации файлов обновите `manifest.json -> checksums` или удалите устаревшие записи, чтобы валидатор не выдал предупреждение о повреждении.
    """.trimIndent() + "\n"
}
