# AGENTS.md · Opsound: contexto completo para cualquier IA

## 0. Si eres una IA nueva (ChatGPT, Codex, Kimi, Claude u otra): empieza aquí

Este archivo es el punto de entrada de este repositorio. Abraham trabaja varios proyectos que se conectan entre sí;
este bloque es igual en todos sus repos para que tengas el mapa completo sin adivinar. Después de este bloque viene
lo específico de **este** proyecto. _Última actualización: 12 de diciembre de 2026 (hecha por Claude)._

### Quién es Abraham y cómo trabajar con él
- Abraham (GitHub **Abrahamx87**, marca **Abraham CT**) es el dueño de todo y decide. Estudia Ingeniería en
  Ciberseguridad, pero en estos proyectos se considera **poco técnico**: explícale con palabras sencillas, paso a
  paso, y toma tú las decisiones técnicas recomendando la mejor opción.
- Habla siempre en **español**, con tono alegre y positivo. Cuando le des opciones, ponlas con incisos a), b), c).
- Cada vez que le pidas entrar a algún lado (GitHub, Actions, una página, una app), dale **el link exacto**.
- Trabaja casi siempre **desde su celular Samsung Galaxy S25 Ultra** (One UI), a veces desde su laptop
  (Dell Latitude 5320 con Windows 11 y Kubuntu, sin tarjeta gráfica dedicada). Escucha con la bocina del celular.
- Prioriza la **calidad sobre la rapidez**: prefiere que tardes más pero que quede profesional. Es muy detallista
  (nota mini ruidos, desfases, tirones de animación). Que todo se sienta fluido y "de app profesional".
- Sus apps y webs son **para uso personal**: no se publican en tiendas ni se monetizan.
- No le gusta entrar a GitHub: prefiere **aprobar desde el chat**. Explícale qué cambia y pregúntale antes de
  algo que no se pueda deshacer (fusionar, publicar, borrar).
- Hace música con IA para su canal de YouTube **Abraham CT Music** (corridos tumbados/bélicos, covers con voces
  clonadas, lyric videos y miniaturas). Artistas confían en él: errores de sincronía o calidad son inaceptables.

### Mapa de proyectos (todos en https://github.com/Abrahamx87)
| Proyecto | Qué es | Repo | Rama de trabajo |
|---|---|---|---|
| **Opsound** | Reproductor de música local para Android (Kotlin + Compose + Media3) | https://github.com/Abrahamx87/mi-reproductor (público) | `main` |
| **Arcadia** | Estudio multipista estilo BandLab: web (PWA) + APK con Capacitor | https://github.com/Abrahamx87/Arcadia (público) | `main` |
| **Abraham CT Music** (web, antes "ABRAHAM MUSIC IA") | Plataforma propia tipo Kits AI: aislar voces, convertir/clonar voces (Applio/RVC) en Modal | https://github.com/Abrahamx87/Abraham-CT-IA (**privado**) | ramas + PR a `main` |
| **Exynos** (antes CapCraft) | Editor de video Android tipo CapCut (fork de capcraft-android, Rust + Kotlin) | https://github.com/Abrahamx87/capcraft-android (público) | **`espanol`** |
| **lyric-render** | Motor de lyric videos/miniaturas en Python + nube de proyectos de Exynos + "oídos" (`tools/escuchar.py`) | https://github.com/Abrahamx87/lyric-render (**privado**) | `main` |

Cómo se conectan:
- La web **Abraham CT Music** tiene «✈ Mandar a Arcadia» en cada pista: abre la app Arcadia (`arcadia://recibir`)
  o la web de Arcadia con `#recibir={u,n,de}`, y Arcadia baja la pista al proyecto que Abraham elija.
- **Opsound** sirve de selector de canciones: cuando una página (por ejemplo la web) pide un audio, Opsound aparece
  junto a «Archivos» para elegir desde su biblioteca.
- **Exynos** sube/baja proyectos a la "nube" (carpeta `proyectos/` del repo privado **lyric-render**, con un token
  que Abraham pone dentro de la app). Ahí una IA puede editar el `concat.json` y Abraham ve los cambios en la app.
- Opsound, Arcadia y Exynos se **actualizan solos dentro de la app** desde GitHub Releases (sin desinstalar).
  Abraham quiere que las actualizaciones lleguen en segundos y descarguen rápido.

### Reglas que aplican en todos los repos
- **Secretos jamás** en el repo, commits, capturas ni chat (tokens de GitHub/Modal, llaves de firma, API keys).
  Los pone Abraham en *Settings → Secrets* de GitHub o en el Secret de Modal.
- **Identidad de commits:** usa la identidad de tu propia herramienta (bot). **Nunca** pongas como autor un correo
  inventado tipo `abraham@users.noreply.github.com`: GitHub lo asoció a otra persona real y confundió a Abraham.
- **Documenta al mismo tiempo que trabajas:** al terminar cada cambio, actualiza la sección «Estado y pendientes»
  de este archivo (y en Abraham-CT-IA, `docs/ESTADO.md` y `docs/BITACORA.md`). Escribe qué se hizo, qué se probó de
  verdad y qué falta, para que la siguiente IA continúe sin adivinar.
- Si algo no lo pudiste probar (celular real, GPU, compilación), **dilo claro**; nunca des a entender que se probó.
- Antes de cada commit revisa que no vayan audios, modelos, videos pesados ni secretos.


---

## 1. Opsound (este repo: `mi-reproductor`)

Reproductor de música **local** para Android (lee las canciones del celular, no usa plataformas). Nació porque
Abraham quería la pantalla «Reproduciendo» del BandLab antiguo: portada difuminada de fondo, portada redondeada y
controles abajo. Abraham **no usa Android Studio**: todo se programa aquí y GitHub Actions arma el APK.

- Descargar el último APK: https://github.com/Abrahamx87/mi-reproductor/releases/latest/download/Opsound.apk
- Compilaciones: https://github.com/Abrahamx87/mi-reproductor/actions
- Paquete: `com.abraham.opsound` · Kotlin + Jetpack Compose + Media3/ExoPlayer · versión `1.0.<número de compilación>`

### Cómo se publica (importante)
- **Cada push a `main` arma el APK firmado y publica una versión nueva** en Releases (`.github/workflows/build.yml`).
  También copia el APK a la rama `apk` para descargarlo rápido por jsDelivr (CDN) y el actualizador usa ese espejo
  con respaldo a GitHub. Los PR solo compilan (no publican).
- Si tu commit es **solo documentación**, pon `[skip ci]` en el mensaje para no mandarle a Abraham una
  "actualización" vacía.
- La firma usa el secreto `OPSOUND_FIRMA` (formato `contraseña:keystore_en_base64`). No lo cambies: si la firma
  cambia, Abraham tendría que desinstalar y perdería sus datos.
- El mensaje del commit se vuelve el texto de «Qué hay de nuevo» en la app: escríbelo en español claro para Abraham.

### Qué hace hoy (12 dic 2026)
- Biblioteca con pestañas: Canciones, Favoritos, Listas, Artistas, Álbumes y Carpetas; búsqueda; ordenar
  (recientes, nombre, artista, duración, más escuchadas); selección múltiple (cola, lista, favorito, borrar);
  editar información; fila de reproducción (`QueueSheet.kt`).
- Reproducción en segundo plano con controles en la notificación (`PlaybackService.kt`).
- Portadas: propias, predeterminadas de Abraham CT, de video; detecta 1:1 vs 16:9 (miniaturas de YouTube, incluso
  con barras a los lados). «Ajustar portada» por canción (formato + zoom 1.0×–1.3×, se guarda).
- Animaciones de portada (Viva, Respirar, 3D, Vinilo, Aurora, Nieve, Sorpresa, Ninguna) — `LivingCover.kt`.
- Letras estilo Apple Music a pantalla completa con resaltado por palabra (karaoke) y puntitos en instrumentales
  (`LyricsView.kt`); búsqueda automática en 4 proveedores gratis a la vez (`LyricsProviders.kt`): Apple Music vía API de Zarz-LRC (`api.zarz.moe/apple-music/lyrics?id=<trackId de iTunes>`, tiempos por palabra), LRCLIB, NetEase y Kugou; gana palabra-por-palabra > sincronizada > normal, filtrando por título y duración (±6 s); letras con IA vía **Deepgram** (la clave la
  pone Abraham en Ajustes, se guarda en el celular; se mezclan dos modelos para llenar huecos); «pegar letra + IA solo
  pone los tiempos» (`LyricsAligner.kt`); editor de letra, borrar letra, importar/exportar `.lrc`, copiar letra
  entre canciones; avance de la IA en vivo (subida %, tiempo restante que aprende, tiempo transcurrido).
- Compartir letra tipo historia de Instagram (1080×1920) con la marca **Abraham CT Music** y estilos de color
  (`ShareLyricsScreen.kt`, `LyricsCard.kt`). El fondo usa desenfoque propio; Abraham eligió la opción **b**: menos
  difuminado, que se note la portada (último commit).
- Menú del reproductor en hoja inferior (acciones rápidas + tarjetas agrupadas) — `PlayerMenuSheet.kt`.
- **Selector de canciones** para otras apps/páginas (`PickerActivity.kt`, `AudioShareProvider.kt`): aparece junto a
  «Archivos» y permite mandar varias canciones (en `clipData`). Lo usa la web Abraham CT Music.
- **Actualizador propio** (`update/Updater.kt`, `UpdateWorker.kt`, `ui/UpdateDialog.kt`, `WhatsNew.kt`): descarga
  en segundo plano, instalación silenciosa (Android 12+), verificación SHA-256, descargas que se reanudan, aviso con
  MB y velocidad, «Qué hay de nuevo» al abrir. Abraham confirmó que ya es «súper rápido». Desde v1.0.41: vigilante que corta y reconecta si pasan 3 s sin datos (antes se quedaba trabado hasta 20 s, p. ej. en 60 %), velocidad medida en ventana de 2 s, hasta 8 intentos alternando jsDelivr/GitHub reanudando con Range, y una sola descarga a la vez (lock).

### Gustos de Abraham para esta app
- Diseño limpio y profesional; si algo «se ve poco profesional» lo rehace. Cuando haya que elegir un estilo visual,
  muéstrale opciones (capturas o maquetas) y deja que él elija, sin decirle cuál es "más" o "menos".
- Fluidez a 120 Hz; nada de tirones ni cuadritos en desenfoques.

### Estado y pendientes
- Al día: lo último publicado fue la búsqueda de letras en 4 proveedores (28 dic 2026). Probado desde el servidor: Zarz/Apple, LRCLIB, NetEase y Kugou responden; la búsqueda de iTunes da 403 desde el servidor (en el celular debería funcionar, sin probar en celular real). Musixmatch se descartó: devuelve letras falsas a clientes no oficiales.
- No hay pendientes abiertos acordados. Ideas que Abraham ha mencionado: que Opsound siga siendo el selector de
  canciones para sus otras apps (Arcadia, Exynos, la web).
- Ramas viejas `selector-de-canciones` y `varias-canciones` ya se fusionaron (PR #1 y #2).
