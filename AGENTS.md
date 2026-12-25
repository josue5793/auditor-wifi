# AGENTS.md — Auditor WiFi

**Antes de tocar código, lee [CONTRIBUTING.md](CONTRIBUTING.md) completo.**
Es la fuente de verdad de cómo se organiza este proyecto, que construyen
varias IA coordinadas por Josue. Este archivo es solo el resumen operativo;
si algo difiere, manda CONTRIBUTING.md.

## Resumen operativo

- Josue reparte el trabajo por número de issue. Una orden corta con números
  de issue autoriza construir esa cadena en orden, con tests y PR; no
  autoriza mergear, publicar ni cerrar issues salvo que la orden o el issue
  lo digan.
- Roles: las IA constructoras construyen su cadena; **Sofia integra**
  (revisa PR, resuelve conflictos, mergea en orden, sube versión, publica
  release y entrega el APK). Nadie más mergea a `main` ni crea tags.
- Nadie escribe directo en `main`: todo por rama y PR. Un issue, una IA,
  una rama con número (`feat/issue-45-clasificacion`). Si un issue ya tiene
  rama o PR de otra IA, no se toca.
- PR apilados solo con dependencia real, declarando el orden de la pila en
  la descripción. Sin dependencia, rama desde `main`.
- CI verde obligatorio para pedir merge; cada PR documenta issues cubiertos,
  verificación y pendiente de campo.
- README y versión solo los toca la integradora en el bump.
- Un issue se cierra solo con su criterio cumplido y evidencia, incluida la
  de campo cuando el issue la pide; mergear no cierra solo.
- Documenta avance y evidencia en cada issue conforme trabajas.
- La evidencia de Josue en su teléfono manda sobre cualquier hipótesis.
- Textos de interfaz en español claro, para técnicos en campo.
