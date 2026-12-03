# 13 — Regresión backend

No se ejecutó la regresión Maven en este entorno ni contra el backend en `:8080`. No invento resultados.

Reproducir (en `PRISALY-Backen`, sin Docker-compartido si no es QA aislado):

```powershell
.\mvnw.cmd -B -pl app -am package -DskipTests
.\mvnw.cmd -B -pl app -am test
.\mvnw.cmd -B -pl app -am -Pdocker-it verify        # needs Docker, bases desechables (Testcontainers + Flyway)
```

Pendientes verificables: `ArquitecturaCapasTest`, `arquitectura` (no se romper contratos), `docs/mapa` SHA vs `git rev-parse`. No se alteró código productivo.

Estado: NO EJECUTADA. Bloqueadores = requiere entorno QA autorizado + Docker + bases desechables (no DB compartida, no migraciones sobre datos reales).
