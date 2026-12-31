# Franca 0.3.9 (81) · Validación local para Google Play

Edición pública con identificador provisional `com.grafito.finanzas.play` y API objetivo 37. Pruebas físicas en el Redmi 23117RA68G con Android API 36, en `com.grafito.finanzas.validation` y su paquete de pruebas. Todo el historial procedía de generadores locales. Las pruebas de interfaz corresponden a la variante de validación. La compilación optimizada se comprobó por separado.

## 1. Consultas y compatibilidad

Inicio obtiene los últimos 50 movimientos, los saldos por cuenta y los totales mensuales. Las transferencias restan en origen y suman en destino sin inflar los ingresos ni los gastos. Los reportes leen el mes elegido y el anterior. El calendario de Inicio y los recordatorios consultan las operaciones vinculadas. El abono a metas consulta el saldo de la cuenta seleccionada.

Se mantuvieron las tablas, los índices y el formato de copia. La actualización temporal de 0.3.8 (80) a 0.3.9 (81) conservó la meta Viaje con S/ 400 ahorrados. El control se hizo sobre la primera compilación de validación de esta versión.

## 2. Memoria y navegación

Movimientos reutiliza el primer grupo de Inicio y amplía la lista en pasos de 50. La combinación de fecha e identificador resuelve empates. La búsqueda aplica los filtros sobre bloques de hasta 750 operaciones, publica las primeras coincidencias y cancela la consulta anterior al cambiar de criterio. Las lecturas completas usan bloques de 1 500 filas y las restauraciones insertan bloques de 1 000 dentro de la transacción.

Aún se carga el historial completo en algunas rutas, entre ellas conciliación, calendario detallado, edición e informes inteligentes. Al desplazarse se conservan las páginas ya visitadas. Las búsquedas de texto poco frecuente pueden necesitar recorrer todas las filas. El límite de la copia cifrada sigue siendo 16 MiB. La prueba de 100 000 registros no certifica una exportación de ese tamaño.

## 3. Integridad y estabilidad

- Se contrastaron los saldos SQL y los totales del mes con FinanceMath, y la lista de identificadores con la generada en cada tamaño.
- Con 10 000 transferencias de la misma fecha se verificaron el orden, los límites de periodo y el paso de página. Tras 500 ediciones, 500 eliminaciones y 40 transferencias concurrentes se restauraron desde una copia cifrada 9 540 operaciones y se contrastaron filas y saldos.
- Se interrumpió una escritura en el proceso de validación y se comprobó el estado al reabrir. Pasaron los siete casos seleccionados de espacio limitado, recreación de pantalla, filtros, deshacer, confirmación concurrente, borrador de transferencia y copia.
- En la compilación final pasaron el cambio de pestaña con búsqueda, la actualización del reporte al editar, el calendario con 10 001 filas, los próximos pagos y el análisis de frases simuladas. No se utilizó el micrófono. Se comprobó el acceso a la segunda página en cada uno de los cuatro tamaños.

## 4. Mediciones con USB

La base de comparación es la primera serie USB de la 0.3.8 en el mismo Redmi. Las cifras corresponden a la segunda serie de la 0.3.9 tras reutilizar las primeras 50 filas y agregar una comprobación de desplazamiento hasta la segunda página. Los tiempos son medianas en milisegundos. Un cambio negativo indica menor tiempo.

| Operación | 1 000 | 10 000 | 50 000 | 100 000 | P90 con 100 000 | Cambio frente a 0.3.8 con 100 000 |
|---|---:|---:|---:|---:|---:|---:|
| Consultas de Inicio | 20,64 | 23,94 | 57,41 | 388,88 | 408,49 | — |
| Lectura completa | 20,07 | 60,83 | 254,98 | 703,68 | 763,65 | −91,9 % |
| Abrir Movimientos | 545,47 | 551,54 | 550,41 | 537,10 | 671,47 | +1,3 % |
| Búsqueda breve | 235,15 | 237,22 | 232,29 | 231,96 | 248,82 | −1,3 % |
| Encontrar el registro más antiguo | 473,00 | 668,03 | 1 530,72 | 2 530,81 | — | — |
| Cambiar de mes | 322,23 | 330,70 | 320,05 | 312,75 | 443,39 | −13,6 % |

Las consultas tienen 15 muestras y las interacciones 7. La búsqueda del extremo más antiguo tiene una sola muestra. La búsqueda breve usa una fila que también puede aparecer al inicio, de modo que su tiempo incluye la respuesta visual y no demuestra por sí solo una búsqueda completa. El caso del extremo antiguo sí exige recuperar un movimiento fuera de la primera página. El tiempo de consultas de Inicio excluye el dibujo de la pantalla.

Los máximos observados de memoria PSS del proceso instrumentado fueron 286 650, 294 039, 333 254 y 357 099 kB en 5, 5, 7 y 11 muestras. El proceso incluye el generador, el historial completo de referencia y el índice de pruebas. El máximo de la 0.3.8 fue 374 892 kB con 100 000 filas. Los puntos de muestreo no son idénticos y no permiten descartar fugas.

En la prueba independiente con 120 cuentas y 6 000 movimientos, abrir Cuentas tardó 702,88 ms de mediana. El P95 de desplazamiento fue 14,16 ms en Cuentas (804 fotogramas) y 18,53 ms en Movimientos (742). No se registraron plazos incumplidos ni informes perdidos.

Se generó otro historial de 100 000 gastos de un sol y se confirmó un saldo de −10 000 000 céntimos. Sin instrumentación activa, tres arranques en frío tardaron 2 344, 2 496 y 2 000 ms según TotalTime de Android. La mediana fue 2 344 ms. Seis segundos después de cada apertura se observaron 199 525, 200 506 y 200 670 kB de PSS. TotalTime mide el inicio de la actividad y no garantiza que se hayan dibujado todos los datos.

Las seis muestras durante 245 segundos indicaron alimentación USB, temperatura de batería de 37,2 a 37,6 °C y estado térmico 2. BatteryStats atribuyó al identificador temporal un incremento de 304,91 segundos de CPU acumulada entre núcleos. La instrumentación y la generación de datos forman parte de esa carga. Por decisión del titular solo se hicieron pruebas con cable. Quedan pendientes la descarga en uso, las ocho horas de reposo y la comparación con avisos opcionales.

Para repetir la comparación, ejecutar LargeHistoryPerformanceTest con francaLargeHistory=true y historySize de 1000, 10000, 50000 y 100000 en ese orden. Guardar el registro FrancaHistoryPerf como perf.log, las salidas de instrumentación como tN y las muestras de dumpsys meminfo como memN, donde N es el tamaño. Usar archivos nuevos por ejecución. Ejecutar `python scripts/comparar_historial.py CARPETA`.

## 5. Paquete de revisión

Pasaron las 136 pruebas unitarias y los siete controles de publicación en Python. Android Lint no informó problemas en validación ni en release. Gradle completó la compilación con advertencias tratadas como errores tras repetir en serie dos ejecuciones que habían coincidido al generar archivos intermedios.

El manifiesto conserva los ocho permisos y seis componentes exportados del inventario. Coinciden los 119 artefactos verificados y OSV no devolvió avisos para las 119 coordenadas consultadas. Se comprobaron la alineación del APK y ocho bibliotecas nativas de 64 bits para páginas de 16 KB. Bundletool 1.18.3 validó el AAB sin firma. SHA-256 del AAB `1aa789fe513bb0981d2058d625fc12f15ad213112a363b63121c8a99417117ae`.

Se mantienen ocho imágenes de la 0.3.6 para revisión y dos vistas web locales en borrador. El ZIP es un paquete de revisión y contiene el AAB sin firma dentro de NO-SUBIR.

No se repitió una inspección de tráfico de terceros. Los controles locales y la consulta de coordenadas públicas a OSV no acreditan el comportamiento de proveedores externos. No se habilitó acceso a notificaciones reales. TalkBack sigue aplazado.

Quedan por confirmar titular, tipo de cuenta, nombre e identificador definitivos, correo, alojamiento y dirección pública de privacidad y soporte, audiencia, distribución, declaraciones y firma. Revisar los recursos con la versión distribuida y ejecutar las pruebas de Play Console cuando haya autorización. La entrega local no se ha firmado ni publicado.

Se retiraron los dos paquetes temporales y sus archivos de prueba. La instalación personal conservó la versión 0.3.4, su identificador de usuario y la misma fecha de actualización. La rama familiar permaneció en `745a017`. No se abrió la base personal.
