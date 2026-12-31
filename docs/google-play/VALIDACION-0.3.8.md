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

## Validación física posterior en Redmi 23117RA68G

Android 16, API 36. Aplicación de validación 0.3.8 (80) de la revisión `c3eb720` y paquete de instrumentación independientes de la instalación personal. Se utilizaron exclusivamente datos simulados. Las cifras incluyen instrumentación y no representan una entrega de producción instalada desde Play.

### Historial con 100 000 movimientos

El caso de prueba restaura 99 998 operaciones antiguas y dos registros de control. Comprueba el recuento completo, que la búsqueda encuentre exactamente el registro esperado y que los gastos de los dos meses sean S/ 15,50 y S/ 20,40. La primera ejecución, con USB, pasó en 242,573 s con las repeticiones incluidas. En muestras del proceso instrumentado se observaron 217 097 kB de memoria PSS al preparar datos y hasta 374 892 kB en la fase de interfaz. Son observaciones puntuales y no una prueba de ausencia de fugas. El estado térmico de Android fue 2 durante las muestras con cable.

| Medición | Muestras | Mediana USB | Mediana segunda ejecución | P90 segunda ejecución |
| --- | ---: | ---: | ---: | ---: |
| Leer todas las filas de Room | 15 | 8738 ms | 7807 ms | 8647 ms |
| Primera búsqueda | 1 | 1029 ms | 902 ms | — |
| Buscar con índice preparado | 15 | 160 ms | 135 ms | 145 ms |
| Crear índice y buscar | 5 | 749 ms | 623 ms | 634 ms |
| Calcular reporte | 15 | 38 ms | 34 ms | 35 ms |
| Abrir Movimientos con datos cargados | 7 | 530 ms | 487 ms | 570 ms |
| Buscar en pantalla | 7 | 235 ms | 230 ms | 239 ms |
| Cambiar mes | 7 | 362 ms | 369 ms | 377 ms |

La segunda ejecución pasó en 213,46 s. Empezó con USB para confirmar el avance y continuó en batería. La lectura de Room no equivale al tiempo de apertura de una pantalla. La primera fase hace varias lecturas completas seguidas y puede permanecer minutos sin mostrar cambios. Priorizar consultas acotadas por fecha y paginación, conservando los totales y la búsqueda sobre todo el historial.

En un ensayo separado de 38,265 s con 6000 movimientos y 120 cuentas, abrir Cuentas tardó 697 ms de mediana. Al desplazar Cuentas se midieron 822 fotogramas con P95 de 13,54 ms. En Movimientos fueron 748 con P95 de 18,51 ms. No hubo incumplimientos de plazo ni informes perdidos en estas muestras.

### Integridad y estabilidad

- Se forzó el cierre de la instalación temporal después de insertar una segunda cuenta dentro de una transacción sin confirmar. El fin anormal de esa escritura fue intencional. La verificación posterior recuperó únicamente la cuenta Control con S/ 123,45.
- La cuota de páginas de la base cifrada produjo un error de espacio sin perder las cuentas ni los movimientos. No se llenó el almacenamiento del teléfono.
- Pasaron la conservación del borrador, la navegación y los filtros tras recrear la pantalla, el guardado y deshacer, el reintento de una transferencia fallida y la confirmación simultánea sin duplicados.
- La restauración de una copia cifrada y la nueva apertura conservaron S/ 400 en la meta Viaje. El caso de copia se repitió antes de la reapertura.
- Tras la segunda ronda de rendimiento se volvió a verificar la meta de S/ 400. No se observaron cierres espontáneos ni ANR en los casos revisados. En total pasaron 11 casos instrumentados distintos, contando una sola vez las repeticiones.

### Batería y límites de la muestra

El primer intento de iniciar el trabajo tras desconectar el cable quedó en espera y se descartó. En la repetición, el inicio de la medición de descarga fue posterior al arranque del ensayo. Los cinco puntos desde inicio hasta fin se registraron antes de reconectar el USB. Se restaron las estimaciones acumuladas de BatteryStats para el identificador de validación sin reiniciar las estadísticas del teléfono.

| Tramo sin carga | Tiempo | Estimación atribuida a la prueba |
| --- | ---: | ---: |
| Parte restante del ensayo de 100 000 | 174 s | 10,0 mAh |
| Desplazamiento y transición | 42 s | 2,3 mAh |
| Reapertura y paso a segundo plano | 14 s | 0,6 mAh |
| Proceso en caché con pantalla encendida | 121 s | Sin incremento visible a resolución de 0,1 mAh |

Los 216 s de carga intensiva representaron aproximadamente 12,3 mAh, incluidos 7,27 mAh de pantalla y 5,00 mAh de CPU. En los 351 s completos la atribución pasó de 16,0 a 28,9 mAh, el indicador permaneció al 66 % y la temperatura de la batería pasó de 35,9 a 35,5 °C. No es una medición de autonomía diaria ni de reposo nocturno. El registro auxiliar indicó un retorno de carro no reconocido después del marcador final, sin afectar a las muestras ni a los dos resultados de instrumentación.

Se desinstalaron ambos paquetes temporales y se eliminó el directorio auxiliar del teléfono. La instalación personal conservó la versión 0.3.4 y la fecha de última actualización. La rama familiar permaneció en `745a017`.

## Pendientes antes de distribuir

Confirmar el titular, tipo de cuenta, nombre, identificador, correo, alojamiento, audiencia, precio, países y firma. Faltan la verificación de servicios externos, las pruebas con la firma de Play, el informe previo y el envío de formularios. La matriz del canal interno incluye uso prolongado y reposo de ocho horas con y sin avisos. El recorrido manual con TalkBack sigue aplazado por decisión del titular. Los ensayos de voz de la 0.3.7 no se contabilizan en esta entrega.

Ver [Consola](CONSOLA.md), [declaraciones](DECLARACIONES.md), [guía de publicación](PUBLICACION.md), [matriz](PRUEBAS.csv) y [guía de participantes](PARTICIPANTES.md).
