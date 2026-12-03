# Arranque reproducible de QA

Desde la raíz del backend en Windows, con Java compatible, Docker Desktop, Python 3 y Postman CLI, empaqueta el JAR y ejecuta el arranque una vez por ambiente.

```powershell
.\mvnw.cmd -B -pl app -am package -DskipTests
python PRISALY_QA_POSTMAN_CIERRE_20261202/ambientes/iniciar.py A
python PRISALY_QA_POSTMAN_CIERRE_20261202/ambientes/iniciar.py B
```

El segundo argumento opcional después de A/B selecciona un JAR específico. La campaña usó el binario de la línea base. Cada proceso Java escucha en loopback y usa un PostgreSQL y un Mailpit exclusivos. Los puertos internos SMTP y PostgreSQL se descubren con Docker.

| Entorno | Perfil Spring | API | Buzón |
|---|---|---|---|
| A | qa-cierre-a | http://127.0.0.1:18082/api | http://127.0.0.1:18182 |
| B | qa-cierre-b | http://127.0.0.1:18083/api | http://127.0.0.1:18183 |

El lanzador fija el contrato M4 bd0052-v013-integral-dc92-sim y las ubicaciones Flyway canónica, dd02b-propuesta, m6-propuesta, d05-propuesta, dc92-propuesta y sim-integral-propuesta. Ambos ambientes admiten login con correo, alta de estudiantes y contraseña docente de práctica. El esquema es idéntico para aislar el efecto de la publicación HTTP. Las propiedades y valores completos de cada proceso están en [iniciar.py](ambientes/iniciar.py). Los conteos de base y versiones efectivas están en evidencias-tecnicas/bd-a.csv y bd-b.csv.

La instalación en 8080 conserva su propia base y su transporte Gmail. En A y B, Postgres, el usuario de prueba y el dominio sintético pertenecen a la fixture; se generan claves criptográficas al arrancar. Para reanudar después de detener Docker, arranca los dos contenedores del ambiente, comprueba y cierra únicamente su proceso Java QA y usa el mismo comando con la ruta explícita del JAR y `--retomar-arranque`. Se generan nuevas claves de sesión; empieza con datos y códigos nuevos.
