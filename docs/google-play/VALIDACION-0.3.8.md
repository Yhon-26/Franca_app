# Franca 0.3.8 (80) · Informe de preparación local

Base de trabajo `9eebebb` en `preparar-publicacion-google-play`. Se conservó la referencia familiar `745a017`. La aplicación de distribución usa el identificador provisional `com.grafito.finanzas.play`. Los ensayos se limitaron a un emulador Android 14 de pruebas sin cuentas reales. La instalación personal y la familiar quedaron fuera del ensayo.

## Alcance de las pruebas

Se aprobaron 136 pruebas unitarias y siete controles de publicación en Python. En Android se ejecutaron selecciones de casos sobre las compilaciones sucesivas de la 0.3.8, con 48 casos instrumentados distintos aprobados al contar las repeticiones exitosas. El historial de dos tamaños cuenta como un caso y la interrupción con reapertura como otro. Se repitieron los casos afectados por las correcciones, no la suite completa. Los resultados de esta versión no sustituyen el informe de Play Console.

La prueba de primer uso en pantalla de 320 × 568 dp y texto al 130 % reveló que la fila decimal necesitaba desplazamiento. Se ajustó la altura disponible para el teclado conservando el acceso al monto. El primer ajuste aún recortaba teclas altas en el ensayo de 320 × 350 dp del formulario. La corrección posterior pasó la comparación de altura visible de las teclas y las pruebas de registro, transferencia y orientación horizontal. También se revisó el registro en perfil de tableta de 1200 × 1600 píxeles con texto al 130 %.

## Identidad y seguridad

SHA-256 del AAB público sin firma — `f6b3954478d0f6a59b6eb3549f1b6b132fa670500abe2516dc7377cdc7254d9f`. Se verificaron la alineación del APK y ocho bibliotecas nativas de 64 bits para páginas de 16 KB. El ZIP incluye las sumas de sus archivos y la guía para revisar el producto. No se debe cargar el ZIP en Play Console.

- API mínima 26 y objetivo 37. El manifiesto de distribución omite INTERNET. Se comprobaron 8 permisos, 6 componentes exportados y las huellas SHA-256 de 119 dependencias de ejecución.
- La consulta por nombre y versión de los 119 componentes públicos Maven a [OSV](https://osv.dev/) no devolvió avisos. Es una consulta puntual con la cobertura del catálogo. Repetir antes del envío. El análisis estático de registros directos en el código principal encontró únicamente un aviso genérico de widgets. No cubre todos los SDK ni todas las rutas dinámicas.
- Se probaron la retirada de consentimiento con un pago en curso, la limpieza de temporales PDF y la minimización de avisos descartados. También se comprobó el bloqueo de importes en widgets y avisos, la contraseña incorrecta y la alteración de una copia.
- El control de publicación rechazó el AAB de la 0.3.7 y detuvo la preparación con la política en borrador. La clave de depuración se utilizó solo en copias de ensayo. El paquete de revisión contiene la entrega sin firma.

## Primer uso y recuperación

Al abrir el registro vacío se indican soles y la función de las cuentas. Se conserva la entrada manual sin permisos opcionales. Movimientos orienta sobre la primera operación y su corrección. La ayuda explica cómo empezar, anotar transferencias y eliminar información. Los estados vacíos de reportes y las pantallas compactas se probaron por separado. La ficha reutiliza las capturas con cuentas pobladas, donde no aparece la nueva indicación inicial. Volver a compararlas antes del envío.

| Ensayo | Resultado |
| --- | --- |
| Actualización de validation 0.3.7 a 0.3.8 | Una primera preparación superó 15 segundos durante la compilación. La repetición con copia cifrada pasó. La actualización conservó la meta Viaje con S/ 400 ahorrados. |
| Cuota de la base cifrada | Se forzó un error de base llena con el límite de páginas de SQLite. Las cuentas y los movimientos anteriores se conservaron. No se llenó el almacenamiento del equipo. |
| Interrupción durante escritura | Tras insertar dentro de una transacción sin confirmar, se detuvo el proceso. Al reabrir solo quedó la cuenta de control con S/ 123,45. |
| Ajustes de las pruebas | La primera cuota no agotaba las páginas reutilizables y la comparación inicial de fechas creaba dos marcas distintas. Se incluyeron las páginas libres y se fijó la fecha sintética. Las dos repeticiones pasaron. |

Para reproducir los dos últimos casos, instalar validation y su APK de pruebas en un emulador desechable. Ejecutar `scripts/probar-recuperacion-play.ps1` con los argumentos `-Serial` y `-AvdTemporal` correspondientes. Sustituye los datos ficticios de esa variante.

## Historial y memoria

Ejecutar `LargeHistoryPerformanceTest` con `-e francaLargeHistory true` y `-e historySize 50000` o `-e historySize 100000`. Se usa 25000 por omisión. Se validan recuentos, búsqueda de un registro único y totales al cambiar de mes.

| Medianas en ms | 50 000 registros | 100 000 registros |
| --- | ---: | ---: |
| Lectura completa de Room, 15 muestras | 2155 | 7280 |
| Búsqueda con índice preparado, 15 muestras | 41 | 68 |
| Abrir Movimientos, 7 muestras | 1384 | 674 |
| Buscar en pantalla, 7 muestras | 309 | 235 |
| Cambiar mes del reporte, 7 muestras | 433 | 357 |

Pasaron ambos tamaños. Las ejecuciones duraron 122 y 193 segundos. Se observaron 208 360 y 288 227 kB de memoria PSS en momentos distintos. Hay distintas cargas de compilación concurrente y calentamiento. No interpretar las cifras como una mejora al duplicar registros ni como una medición de producción. La lectura inicial completa con 100 000 movimientos merece seguimiento en equipo real. Considerar consultas por periodo y paginación si se reproduce la demora.

## Comprobantes y red

La imagen ficticia de la prueba contiene S/ 12,50. Con conectividad y el módulo local de reconocimiento latino, ML Kit produjo «S/ 12. 50». Antes de corregirlo, la vista de revisión proponía S/ 12,00. Se reprodujo con la imagen incluida en androidTest. Ahora el lector acepta espacios horizontales junto al separador y evita quedarse con la parte entera ante decimales inválidos. Las pruebas unitarias incluyen espacios finos y no separables, comas, puntos, letras y saltos de línea. La revisión desde el paquete optimizado mostró S/ 12,50 sin guardar. También se comprobó el error de acceso al documento al compartirlo sin una concesión de lectura válida.

Se comprobó la conectividad de Android y se forzó la actualización de las estadísticas por UID antes y después del OCR. Apareció el estado de primer plano del paquete público, sin registros de bytes atribuidos a ese UID en las muestras. No aparecieron el concepto, el importe ni la referencia sintética buscados en el registro de ese proceso. Esto no equivale a captura completa de tráfico ni permite atribuir diagnósticos del proveedor. Verificar por separado servicios de reconocimiento externo, ML Kit y copias a proveedores durante la prueba interna antes de completar Seguridad de datos.

## Pendientes antes de distribuir

Confirmar el titular, tipo de cuenta, nombre, identificador, correo, alojamiento, audiencia, precio, países y firma. Faltan la verificación de servicios externos, las pruebas con la firma de Play, el informe previo y el envío de formularios. En equipo físico quedan el uso prolongado y la medición en reposo. El recorrido manual con TalkBack sigue aplazado por decisión del titular. Los ensayos de voz de la 0.3.7 no se contabilizan en esta entrega.

Ver [Consola](CONSOLA.md), [declaraciones](DECLARACIONES.md), [guía de publicación](PUBLICACION.md), [matriz](PRUEBAS.csv) y [guía de participantes](PARTICIPANTES.md).
