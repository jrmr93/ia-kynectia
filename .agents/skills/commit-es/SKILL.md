---
name: commit-es
description: Genera mensajes de commit de Git en español siguiendo Conventional Commits a partir de los cambios staged (o del working tree si no hay cambios en stage).
---

# Generar mensaje de commit en español

1. Ejecuta `git status --short` y `git diff --staged --stat`.
   - Si hay cambios preparados en stage, revisa `git diff --staged`.
   - Si no hay cambios en stage, revisa `git diff --stat` e indica claramente al usuario que todavía no están en stage.
2. Redacta un mensaje de commit **en español** siguiendo Conventional Commits (`feat:`, `fix:`, `refactor:`, `chore:`, `docs:`, `style:`, `perf:`):
   - Primera línea clara y concisa (máx. ~72 caracteres) en modo imperativo o descriptivo en español.
   - Cuerpo breve con viñetas resumiendo los cambios principales por módulo (`backend`, `frontend`, `android-tv`, `android-mobile`) si hay múltiples cambios.
3. Entrega el mensaje en un bloque de código listo para copiar/pegar en el cuadro de Git. **No** ejecutes `git commit` ni `git push` salvo que el usuario lo pida explícitamente.
