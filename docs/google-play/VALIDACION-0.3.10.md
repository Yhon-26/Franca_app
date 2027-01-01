# Franca 0.3.10 (82) · Validación local de la edición pública

Rama preparar-publicacion-google-play. Identificador provisional com.grafito.finanzas.play, API objetivo 37. Se utilizaron datos ficticios en com.grafito.finanzas.validation y su paquete de instrumentación. Se verificó aparte el AAB optimizado sin firma. El resultado se limita a los casos ejecutados y no equivale a una prueba distribuida desde Google Play.

## 1. Copias y recuperación

La aplicación comprime el contenido con GZIP antes de cifrarlo con el mecanismo autenticado existente. El formato interno 2 separa los metadatos JSON del historial binario y procesa los movimientos en grupos de 500. Al leer, verifica la autenticidad antes de descomprimir y acota la cantidad de filas, el tamaño de los campos y los metadatos. Se mantiene la importación del JSON anterior. Las ediciones anteriores no pueden abrir una copia nueva.

En el Redmi se exportó a un archivo temporal, se reemplazó el historial de prueba por uno vacío, se abrió la revisión, se verificó que todavía no había movimientos y se restauró la copia. La comparación incluyó filas, cuentas, categorías, atajos, presupuesto, meta, evento, deuda y saldos. Los tiempos incluyen exportar, vaciar el historial simulado, revisar, restaurar y comprobar los datos.

| Movimientos | Bytes cifrados | Tiempo total |
|---:|---:|---:|
| 1 000 | 11 490 | 8,70 s |
| 10 000 | 105 633 | 9,91 s |
| 50 000 | 523 012 | 13,72 s |
| 100 000 | 1 044 089 | 18,36 s |

Las notas de prueba se repiten mucho. Los archivos reales pueden ser mayores. El límite es 32 MiB cifrados, con hasta 16 MiB de metadatos y 100 000 movimientos. Se mantienen en memoria la instantánea y el contenido comprimido. No se ha medido el peor caso con notas extensas y referencias únicas en todos los registros.

Se comprobó la lectura de una copia del formato anterior. Se rechazaron contraseña incorrecta, truncamiento, alteración del archivo, contenido comprimido incompleto y cuenta predeterminada inválida. Los datos simulados permanecieron intactos tras los rechazos. La actualización temporal de 0.3.9 a 0.3.10 conservó la meta Viaje con S/ 400.

## 2. Rendimiento

Movimientos conserva puntos de continuación por fecha e identificador. Muestra páginas de 50 y permite cambiar de grupo tras 200 filas. La búsqueda por nota filtra candidatos en SQL y verifica las coincidencias con el buscador de Franca. Se probaron tildes, caracteres combinados y términos que también pueden ser cuentas, importes o tipos de movimiento.

Calendario carga el mes con margen para las semanas adyacentes, los vínculos y los candidatos cercanos a cada evento. El centro financiero acota el periodo de análisis y la conciliación lee movimientos de la cuenta elegida. La edición, algunas preguntas y los respaldos aún pueden necesitar el historial completo.

Mediciones en el mismo Redmi con USB y 100 000 filas. Las medianas de la interfaz utilizan siete muestras, las consultas quince y la búsqueda más antigua solo una por versión. Las condiciones de carga del equipo varían.

| Operación | 0.3.9 | 0.3.10 | Objetivo |
|---|---:|---:|---:|
| Consultas de Inicio | 389 ms | 675 ms | Seguimiento |
| Lectura completa | 704 ms | 922 ms | Seguimiento |
| Abrir Movimientos | 537 ms | 569 ms | 450 ms |
| Búsqueda reciente | 232 ms | 222 ms | Seguimiento |
| Buscar el registro más antiguo | 2 531 ms | 1 070 ms | 1 000 ms |
| Cambiar mes | 313 ms | 281 ms | 300 ms |
| Inicio en frío | 2 344 ms | 2 441 ms | 2 000 ms |

Los tres arranques en frío con 100 000 filas simuladas tardaron 2 441, 2 247 y 2 448 ms según TotalTime de Android. A los seis segundos se observaron 192 827, 193 859 y 193 362 kB de PSS. TotalTime mide el inicio de la actividad y no asegura que todo el contenido esté listo. El máximo de memoria PSS del proceso instrumentado fue 354 673 kB en 13 muestras. El proceso incluye datos de referencia y pruebas. El AAB incluye baseline.prof y baseline.profm. Queda por medir un perfil específico de Franca en una compilación optimizada instalada desde Play.

En desplazamiento se observaron 1 237 fotogramas en Cuentas y 1 150 en Movimientos. El percentil 95 fue 13,07 y 17,49 ms, respectivamente. Se perdieron tres informes de Cuentas. No se registraron plazos incumplidos en las muestras recibidas.

## 3. Interfaz y accesibilidad

Se probaron la interfaz del selector de copias con destinos simulados, la búsqueda entre pestañas, el cambio de grupo y regreso, la restauración de filtros y del borrador, el teclado, los tamaños de texto al 150 % y 200 %, contraste, controles accesibles y temas claro y oscuro. En el emulador API 34 se deshabilitaron datos móviles y wifi para las pruebas de navegación y bloqueo. En el emulador con ancho equivalente a tableta y sin conexión pasaron el recorrido visual, el balance con letra grande y seis casos con frases simuladas. Android mostró un aviso de espera de la interfaz del sistema durante el arranque del emulador. Tras esperar se completaron los cinco casos iniciales.

Se interrumpió una serie al pausar el trabajo. En la reanudación, el caso de sugerencias del calendario se detuvo durante el recorrido de guardado. Se ajustó la prueba para esperar el cierre del editor y verificar después el nombre y la periodicidad en la base. Pasaron la repetición y la comprobación de próximos pagos. En la serie de 35 casos se cuentan siete éxitos previos a la interrupción, 26 de la serie separada y los dos de calendario. La validación con TalkBack sigue pendiente por decisión del titular.

## 4. Privacidad y consumo

Se probaron la elección del modo de voz, la desactivación de captura, la minimización de avisos descartados, la limpieza de archivos temporales, el bloqueo de pantallas y la ocultación de importes en widgets y avisos simulados. No se concedió acceso a notificaciones reales. No se utilizó el micrófono ni se analizaron datos bancarios personales.

Durante los 132 segundos de historial y desplazamiento, Android informó alimentación USB, temperatura de batería de 36,1 a 37,1 °C y estado térmico 2. BatteryStats atribuyó 155,39 segundos acumulados de CPU al identificador de prueba entre varios núcleos. Incluye la instrumentación. Quedan pendientes la descarga sin cable y las ocho horas de reposo con y sin avisos. No se extrapola autonomía.

## 5. Revisión de publicación

Pasaron 136 pruebas unitarias y siete controles de publicación en Python. Gradle completó la compilación con advertencias tratadas como errores. Android Lint no informó problemas en validación ni en release. El manifiesto mantiene ocho permisos y seis componentes exportados. Coinciden los 119 artefactos de ejecución y la consulta de sus coordenadas públicas a OSV no devolvió avisos. No se verificaron transmisiones de proveedores externos en una versión distribuida.

Se comprobó la alineación del APK y de ocho bibliotecas de 64 bits para páginas de 16 KB. Bundletool validó el AAB sin firma. SHA-256 del AAB `6db9e4da8011820eb16c576f6597ad681b9b9a834dbb89c8ad9b3ca2cfaad071`.

Los ocho PNG incluyen seis capturas de la interfaz con datos simulados, el gráfico y el icono. Se revisaron sus dimensiones y píxeles. El ZIP es solo para revisión. La política y la ayuda web siguen siendo borradores locales. Faltan confirmar titular y tipo de cuenta, identidad pública, contactos y alojamiento, audiencia, países, precio, declaraciones, firma y pruebas en Play Console.

Se retiraron las instalaciones temporales del Redmi y del emulador. La instalación personal conservó su identificador, la versión 0.3.4 y la fecha de actualización. La rama familiar permaneció en 745a017.
