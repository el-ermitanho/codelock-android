# CodeLock — preguntas al desbloquear

<p align="center"><img src="docs/carta.svg" alt="V · El Hierofante" width="180"></p>


App Android que te hace una pregunta (programación u otros temas) cada vez que desbloqueas
el celular. Respondes, ves si acertaste y por qué, y sigues con lo tuyo.

## Qué hace

- **Detecta el desbloqueo** y abre una pregunta de opción múltiple.
- **Frecuencia configurable:** en cada desbloqueo, o como mínimo cada 5, 15, 30 o 60 minutos.
- **Temas activables:** además de los libros, trae «Preguntas generales»: 20 preguntas que no están en
  ningún libro (Programación, Kotlin, Python, SQL, Git, HTTP y APIs). Puedes apagar lo que no quieras.
- **Libros por partes:** en la pantalla principal sale el título de cada libro; al entrar, sus niveles,
  y dentro de cada nivel, sus capítulos. Cada paso tiene su interruptor, y apagar el libro conserva
  lo que elegiste por dentro.
- **Ampliable a cualquier tema** importando un archivo JSON (Historia, Inglés, Matemáticas…),
  sin tocar el código.
- **Elige preguntas con inteligencia:** prioriza las que nunca viste, repite más las que fallas,
  trae de vuelta las que no ves hace días y evita repetir las últimas 10.
- **Explicación** después de cada respuesta, y un botón "Otra pregunta".
- **Estadísticas:** respondidas y porcentaje de aciertos.
- Se vuelve a activar sola al reiniciar el celular.

## Conectar con El Buey

[El Buey](https://github.com/el-ermitanho/el-buey) lleva el plan de estudio en el PC de la casa. Conectado:

- **Practicar un capítulo**: desde El Buey, «Practicar en CodeLock» abre sus 5 preguntas seguidas. Con 4 aciertos queda **dominado**.
- También cuenta lo que respondes al desbloquear: valen las últimas 5 preguntas distintas de cada capítulo.
- Los capítulos que ya viste y te falta dominar **salen más** al desbloquear.

Se conecta en el celular desde El Buey: **Ajustar → CodeLock → Conectar CodeLock**. La app pregunta antes. Usa el mismo certificado que instalaste para El Buey y no puede hablar con páginas de internet (`res/xml/red.xml`). Solo envía el código del capítulo, los aciertos y la hora.

## Cómo funciona por dentro

1. `UnlockService` es un servicio en primer plano (con una notificación discreta) que escucha
   `ACTION_USER_PRESENT`, el aviso que Android envía justo al desbloquear. Desde Android 8 ese
   aviso no llega a receptores del manifiesto; por eso se registra dentro del servicio.
2. `QuestionLauncher` revisa la frecuencia y abre `QuestionActivity`.
3. Android no deja que una app en segundo plano abra pantallas, salvo que tenga el permiso
   **"Mostrar sobre otras apps"**. Sin ese permiso, CodeLock avisa con una notificación
   ("Tienes una pregunta") que abre la pregunta al tocarla.
4. Las preguntas y tu historial se guardan en Room (SQLite): tablas `categories`,
   `questions` y `answer_log`.

## Abrir y probar

1. Android Studio → **Open** → carpeta `codelock-android`. Espera el Gradle Sync.
2. Conecta tu celular por USB (con depuración USB activada; ver el README de AudioNovel) y
   pulsa **Run ▶**. Esta app conviene probarla en un celular real: el emulador no simula bien
   el bloqueo y desbloqueo.
3. En la app:
   - Activa **Preguntar al desbloquear**.
   - Concede **Mostrar sobre otras apps** y **Notificaciones**.
   - Recomendado: **Batería sin restricciones**, para que el sistema no cierre CodeLock.
4. Bloquea y desbloquea el celular: debería aparecer la pregunta.

Mismas versiones que AudioNovel: AGP 9.4.0 con Kotlin integrado 2.4.10, Gradle 9.6.0,
Compose BOM 2026.09.00, Room 2.8.5 y Hilt 2.60.1.

### Si la pregunta no aparece al desbloquear

- Revisa que los permisos de la pantalla principal tengan la marca ✓.
- **Xiaomi / Redmi / POCO:** en Ajustes → Apps → CodeLock → Otros permisos, activa
  "Mostrar ventanas emergentes mientras se ejecuta en segundo plano" y "Inicio automático".
- **Samsung:** en Batería, quita CodeLock de "Apps en suspensión".
- **Huawei / Honor / OPPO / Vivo:** busca "Inicio automático" o "Administrar inicio" y permite CodeLock.
- Con el bloqueo de pantalla en "Ninguno", algunos celulares envían el aviso al encender
  la pantalla en lugar de al desbloquear.

## Importar preguntas (formato JSON)

Botón **Importar preguntas (JSON)** en la pantalla principal. Las preguntas repetidas
(mismo tema y mismo enunciado) se ignoran, así que puedes importar el mismo archivo
actualizado varias veces.

```json
{
  "version": 1,
  "categories": [
    {
      "name": "Historia",
      "questions": [
        {
          "statement": "¿En qué año llegó el ser humano a la Luna?",
          "options": ["1965", "1969", "1972", "1975"],
          "correct": 1,
          "explanation": "La misión Apolo 11 alunizó en julio de 1969.",
          "difficulty": 1,
          "source": "NASA · Apollo 11",
          "sourceUrl": "https://www.nasa.gov/mission/apollo-11/"
        }
      ]
    }
  ]
}
```

| Campo | Obligatorio | Detalle |
| --- | --- | --- |
| `name` | Sí | Nombre del tema. Si ya existe, las preguntas se agregan a ese tema. Con la forma `Libro · Nivel`, se agrupa bajo el libro. |
| `statement` | Sí | El enunciado. |
| `options` | Sí | Entre 2 y 6 opciones. |
| `correct` | Sí | Posición de la opción correcta, **contando desde 0** (la primera es 0). |
| `explanation` | No | Se muestra después de responder. |
| `difficulty` | No | 1 (fácil) a 3 (difícil). Por ahora se guarda para usarla más adelante. |
| `source` | No | De dónde sale la pregunta (nombre de la documentación). Se muestra en «De dónde sale». Con la forma `Libro · Cap. 01 Título`, el capítulo se puede apagar. |
| `sourceUrl` | No | Enlace `https://` a esa documentación: botón **Ver documentación**. Sin enlace, el botón es **Buscar en la web** (busca la pregunta). |

Si importas otra vez un archivo con preguntas que ya tenías, a las que no tenían fuente se les agrega.

### «No sé» y «De dónde sale»

- **No sé**: debajo de las opciones. Muestra la respuesta y la explicación sin contarla como error en tu porcentaje; la pregunta vuelve pronto, igual que una fallada.
- **De dónde sale**: después de responder, la fuente de la pregunta y el botón para abrir la documentación en el navegador. Las 20 preguntas generales ya traen su fuente (documentación oficial de Kotlin, Python, PostgreSQL, el libro Pro Git, MDN o Wikipedia).

El banco inicial está en `app/src/main/assets/questions_seed.json` y usa este mismo formato;
sirve de ejemplo. Al abrir la app se cargan **todos** los `.json` de `assets/` (las repetidas se
ignoran), así que agregar un banco es soltar su archivo ahí.

### Banco «Programación desde cero»

`assets/programacion-desde-cero.json`: 120 preguntas del libro *Programación desde cero*
(5 por capítulo, 24 capítulos) en tres temas que puedes activar o desactivar por separado:
**Nivel 1 Fundamentos**, **Nivel 2 Desarrollo práctico** y **Nivel 3 Profundización**.
Cada pregunta dice de qué capítulo sale («Programación desde cero · Cap. 07 …») y, cuando
aplica, enlaza la documentación oficial de Python o Git. Es el mismo archivo que usa
CodeLock para Windows en `preguntas/`.

### Banco «Pruebas de software desde cero»

`assets/pruebas-desde-cero.json`: 126 preguntas del libro *Pruebas de software desde cero*
(5 o 6 por capítulo, 24 capítulos) en tres temas: **Nivel 1 Fundamentos**, **Nivel 2
Automatización** y **Nivel 3 Profundización**. Cada pregunta cita su capítulo («Pruebas desde
cero · Cap. 14 …») y, cuando aplica, enlaza la documentación oficial (pytest, Playwright,
Maestro, OWASP, WCAG, AWS CDK…). Es el mismo archivo que usa CodeLock para Windows en `preguntas/`.

### Banco «Git en equipo desde cero»

`assets/git-en-equipo-desde-cero.json`: 120 preguntas del libro *Git y trabajo en equipo desde cero*
(5 por capítulo, 24 capítulos) en tres temas: **Nivel 1 Fundamentos**, **Nivel 2 Historia y
seguridad** y **Nivel 3 Equipo y entrega**. Cada pregunta cita su capítulo («Git en equipo desde
cero · Cap. 11 …») y, cuando aplica, enlaza la documentación oficial (Git, SemVer, Azure DevOps…).
Es el mismo archivo que usa CodeLock para Windows en `preguntas/`.

### Bancos de la biblioteca «desde cero»

Otros 15 libros de la biblioteca, cada uno en su archivo de `assets/`: 120 preguntas por libro
(5 por capítulo, 24 capítulos), 1.800 en total. Cada libro trae tres temas, uno por nivel. Cada
pregunta cita su capítulo («MySQL desde cero · Cap. 10 …») y, cuando aplica, enlaza la
documentación oficial. Son los mismos archivos que usa CodeLock para Windows en `preguntas/`.

| Archivo | Libro | Niveles 1, 2 y 3 |
| --- | --- | --- |
| `angular-desde-cero.json` | Angular desde cero | Fundamentos · Aplicaciones reales · Profundización |
| `aws-serverless-desde-cero.json` | AWS serverless desde cero | Fundamentos · Servicios y flujos · Operación y producción |
| `ciberseguridad-aplicada-desde-cero.json` | Ciberseguridad desde cero | Fundamentos · Aplicaciones seguras · Sistemas y equipo |
| `datos-sql-analitico-desde-cero.json` | Datos y SQL desde cero | Fundamentos · Análisis con SQL · Del dato al informe |
| `devsecops-desde-cero.json` | DevSecOps desde cero | Fundamentos · Controles del pipeline · Entrega segura |
| `gestion-agil-desde-cero.json` | Gestión ágil desde cero | Fundamentos · Planificar y priorizar · Métricas y equipo |
| `ia-desarrolladores-desde-cero.json` | IA para desarrolladores desde cero | Fundamentos · Agentes y herramientas · Uso profesional |
| `iac-desde-cero.json` | Infraestructura como código desde cero | Fundamentos · Ambientes y herramientas · Entrega segura |
| `linux-powershell-desde-cero.json` | Linux y PowerShell desde cero | Fundamentos · Texto y scripts · Operación segura |
| `mysql-desde-cero.json` | MySQL desde cero | Fundamentos · Consultas y transacciones · Producción |
| `observabilidad-desde-cero.json` | Observabilidad desde cero | Fundamentos · Métricas, trazas y alarmas · Operación e incidentes |
| `privacidad-cumplimiento-desde-cero.json` | Privacidad y cumplimiento desde cero | Fundamentos y ley · Controles técnicos · Programa y evidencia |
| `redes-desde-cero.json` | Redes desde cero | Fundamentos · HTTP, TLS y servicios · Redes en la nube |
| `sistemas-distribuidos-desde-cero.json` | Sistemas distribuidos desde cero | Fundamentos · Mensajes y resiliencia · Consistencia y evolución |
| `typescript-nodejs-desde-cero.json` | TypeScript y Node.js desde cero | Fundamentos · Asincronía y datos · Calidad y producción |

### Bancos de IA, nivel intermedio

Tres libros de la biblioteca, cada uno en su archivo de `assets/`: 50 preguntas por libro (5 por
capítulo, 10 capítulos), 150 en total. Cada libro es un solo tema y cada pregunta cita su capítulo.
Se generan en `biblioteca-desde-cero` con `herramientas/empaquetar.py`; los cambios se hacen allá.

| Archivo | Tema |
| --- | --- |
| `rag-evaluacion-intermedio.json` | RAG y evaluación: nivel intermedio |
| `agentes-mcp-intermedio.json` | Agentes y MCP: nivel intermedio |
| `modelos-locales-intermedio.json` | Modelos locales y en el celular: nivel intermedio |

## Pruebas automáticas

```bash
./gradlew test
```

Prueban la frecuencia mínima y la elección de preguntas (que no se repitan las recientes y
que las falladas salgan más seguido).

## Estructura (MVVM, guía oficial de arquitectura)

```
app/src/main/java/io/github/el_ermitanho/codelock/app/
  domain/        reglas puras: frecuencia y elección de la siguiente pregunta
  data/
    db/          Room: temas, preguntas, historial de respuestas
    QuestionImporter.kt    importar JSON (también carga el banco inicial)
    QuestionRepository.kt  siguiente pregunta, guardar respuestas
    SettingsRepository.kt  activado, frecuencia, última pregunta
  unlock/        servicio de desbloqueo, lanzador, arranque, notificaciones
  ui/
    home/        pantalla principal: activar, permisos, frecuencia, temas, progreso
    question/    pantalla de la pregunta
  di/            módulos de Hilt
```

## Ideas para las siguientes versiones

- Generar preguntas nuevas con Claude a partir de un tema o de tus apuntes.
- Repetición espaciada más completa usando la dificultad.
- Preguntas de respuesta escrita o de completar código, además de opción múltiple.
- Sincronizar preguntas desde un servidor (WorkManager).

## Instalar y actualizar

APK OTA: [CodeLock](https://github.com/el-ermitanho/el-ermitanho.github.io/releases/download/codelock-ultima/codelock.apk).
Detalles de firma y publicación en [docs/ota.md](docs/ota.md).
