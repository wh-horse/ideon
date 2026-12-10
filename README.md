# Ideon

*Think. Connect. Create.*

**Ideon** — легковесное offline-first Android-приложение для визуального проектирования цифровых продуктов (**Visual Product Design Environment**).

## Архитектура модулей

- [`:core:model`](core/model) — чистая Kotlin-модель графа (`CanvasProject`, `GraphNode`, `GraphEdge`, `GraphGroup`), AST блочного JSON (`BlockDocument`), модель скетчей (`SketchDocument`), пространственное отсечение, автовыравнивание и история Undo/Redo.
- [`:core:format`](core/format) — кодек и валидатор открытого переносимого формата `.ideon` (**ICF 1.0**: ZIP + `manifest.json` + `AGENTS.md` + `graph.json` + `nodes/*/node.json` + `nodes/*/page.md` + `sketches/` + `assets/` + `state/`).
- [`:core:storage`](core/storage) — облегчённое локальное хранилище на базе `SQLite` (WAL, внешние ключи, коалесцированное автосохранение, снимки ревизий).
- [`:app`](app) — Android UI на Jetpack Compose с GPU-ускоренным 2D-движком бесконечного холста (`Canvas`, многоуровневая точечная сетка, динамический LOD, мини-карта, жесты pinch-zoom/pan/fling) и редактором страниц `Page Editor` на базе блочного JSON.

## Сборка и тесты

```powershell
.\gradlew.bat :core:model:test :core:format:test :app:testDebugUnitTest
.\gradlew.bat :app:assembleRelease
```

См. также документацию формата [ICF 1.0](docs/ICF-1.0.md).
