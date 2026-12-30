# Franca 0.3.6 (78) · Validación previa a Google Play

Se trabajó en `preparar-publicacion-google-play` con datos sintéticos. La rama familiar permaneció en `745a017`. El identificador público provisional sigue siendo `com.grafito.finanzas.play`. No se cambiaron los permisos, la estructura de la base ni el formato de las copias.

## Historial

Para formar el índice de búsqueda se agrega el texto de la nota directamente al campo de cada movimiento. Los caracteres ASCII imprimibles y las vocales acentuadas del español, la eñe y la u con diéresis se procesan en una pasada. Si se encuentra otro carácter se vuelve a procesar la nota completa con el normalizador Unicode existente. Los términos de búsqueda se siguen separando por espacios. Las pruebas cubren espacios repetidos, marcas combinadas, otros alfabetos, emoji, montos, cuentas, fechas y categorías.

### Medición

Se recompiló 0.3.5 desde el commit `9185270` en un directorio temporal. Ambas versiones pasaron el mismo escenario con instalaciones limpias consecutivas en el mismo emulador. La columna de muestras indica el número de ejecuciones por versión. Se informa la mediana cuando hay varias muestras.

| Operación | Muestras | 0.3.5 | 0.3.6 |
| --- | ---: | ---: | ---: |
| Primera búsqueda lógica | 1 | 6519 ms | 863 ms |
| Búsqueda con índice preparado | 15 | 38 ms | 46 ms |
| Abrir historial | 7 | 820 ms | 766 ms |
| Buscar en pantalla | 7 | 628 ms | 573 ms |
| Cambiar mes del reporte | 7 | 426 ms | 385 ms |

La primera consulta lógica consumió un 86,8 % menos tiempo en esta comparación. La consulta con índice preparado tardó 8 ms más. El resultado inicial es una muestra por instalación y la prueba de interfaz incluye esperas de Compose. No extrapolar estas cifras al Redmi ni compararlas directamente con emuladores de otra resolución.

Se usó el emulador x86_64 API 34, pantalla de 1080 × 1920 a 380 dpi, con renderizado por software. La prueba `LargeHistoryPerformanceTest` inserta 25 000 movimientos, comprueba el único resultado de «focolima» y cambia entre dos reportes de importes conocidos. Se lanzó con el argumento de instrumentación `-e francaLargeHistory true`.

En la primera ejecución de 0.3.6, la búsqueda inicial tardó 801 ms. La mediana de cinco índices nuevos con el proceso ya activo fue 289 ms. El PSS observado durante la instrumentación fue 236 342 kB, una muestra puntual. El caso independiente de 5 000 movimientos verificó que al cambiar de pestaña se mantiene la consulta y que el historial no se modifica.

La prueba de desplazamiento con `-e francaScrollPerf true` registró en historial 88 de 327 fotogramas fuera de plazo, con percentil 95 de 62,7 ms. En cuentas fueron 76 de 350, con percentil 95 de 55,4 ms. Repetir en un teléfono con compilación optimizada antes de emitir conclusiones sobre fluidez en producción.

## Pruebas funcionales

- 132 pruebas unitarias aprobadas, sin fallos ni omisiones. Gradle en modo de fallo por avisos. Lint de release y validation sin incidencias.
- 31 casos instrumentados distintos aprobados. Se combinaron una selección de 27 casos, dos de rendimiento y tres de accesibilidad, voz y capturas. El recorrido visual está incluido en dos grupos. No se repitió toda la suite de 0.3.5.
- Se corrigieron dos problemas de las pruebas nuevas. La captura usa categorías ficticias con identificadores únicos. La prueba de foco recorre los descendientes virtuales de Compose y pide exploración táctil a UiAutomation durante el caso, restaurando su configuración al terminar.
- Accesibilidad verificada con texto al 200 % en ancho compacto, contraste de ambos temas, teclado horizontal, estado de carga, etiquetas y acciones. Mediante el árbol de Android se enfocó y activó Registrar movimiento, se localizó Dictar movimiento y se cerró el formulario sin registrar gastos.
- Voz simulada con frases inyectadas y avisos ficticios. Se revisaron gasto, ingreso, transferencia, dos gastos, corrección, aporte, recordatorio y clasificación de avisos de Plin y Yape. La pregunta «¿Cuánto gasté hoy?» devolvió S/ 30,50 por dos gastos y excluyó una transferencia de S/ 50. Se probó por separado el consentimiento para el dictado.

## Prueba física en Redmi 23117RA68G

Se instalaron los paquetes temporales de validación e instrumentación de 0.3.6, separados de la edición personal. Se usaron registros inventados y avisos sintéticos. No se habilitó el lector de notificaciones bancarias. Los resultados corresponden a la variante de validación del commit `d31f5ee`.

### Rendimiento en el teléfono

La primera ejecución perdió la jerarquía de Compose durante una búsqueda. La repetición completa pasó los dos casos de rendimiento. La primera consulta lógica tardó 289 ms en el intento interrumpido y 281 ms en el completo. Los siguientes valores corresponden a la ejecución completa.

| Operación con 25 000 movimientos | Muestras | Mediana | Percentil 90 |
| --- | ---: | ---: | ---: |
| Leer el historial desde Room | 15 | 425 ms | 429 ms |
| Buscar con un índice nuevo en el proceso activo | 5 | 162 ms | 186 ms |
| Buscar con el índice preparado | 15 | 35 ms | 40 ms |
| Abrir Movimientos | 7 | 486 ms | 534 ms |
| Buscar en pantalla | 7 | 225 ms | 262 ms |
| Cambiar el mes del reporte | 7 | 299 ms | 339 ms |

Con 6 000 movimientos, abrir Cuentas tardó 593 ms de mediana en cinco intentos. En ocho desplazamientos por pantalla, Android registró 800 fotogramas en Cuentas y 792 en Movimientos, con percentiles 95 de 11,94 ms y 17,11 ms respectivamente. No se registraron incumplimientos de plazo ni informes perdidos. Estas muestras no garantizan el rendimiento con otros equipos o cargas.

### Accesibilidad y voz

Pasó la prueba de foco con exploración táctil de Android. Se abrió el registro, se localizó el micrófono y se cerró sin guardar. Pasaron además 15 pruebas de interfaz, accesibilidad y entradas simuladas, entre ellas texto al 200 %, contraste, orientación horizontal, filtros, teclado, consentimiento y tres tipos de movimiento.

| Caso de voz | Evidencia en el Redmi |
| --- | --- |
| Un gasto | El usuario confirmó el guardado y la prueba verificó un único gasto de S/ 15 en Efectivo, Transporte y una nota con «taxi». |
| Dos gastos | El usuario confirmó ambos registros. Se verificaron S/ 15 en Alimentación y S/ 3 en Transporte con Yape. |
| Consulta de gastos | El usuario dictó «¿Cuánto gasté hoy?». La respuesta fue S/ 30,50 por dos gastos de S/ 12,50 y S/ 18. Se excluyó la transferencia de S/ 50 y se conservaron los tres movimientos. Pasó `askWithRealVoice`. |
| Plin simulado | El usuario dictó en el aviso ficticio de S/ 3,50. Se verificaron el gasto en Interbank, la categoría Transporte, el concepto «Taxi al trabajo» y el identificador del destinatario simulado. Tras 5,5 segundos seguía habiendo una sola operación, sin aviso pendiente. Pasó `liveVoiceOnSimulatedPayment`. |

En la primera sesión vencieron los tiempos de espera de la consulta y del aviso de Plin. En la segunda se interrumpió la conexión USB durante el primer intento de consulta. Tras reconectar el teléfono, las dos pruebas se completaron con el micrófono del Redmi y la participación del usuario.

**TalkBack.** Android confirmó que el lector y la exploración táctil estuvieron activos. El usuario confirmó los anuncios de «Registrar movimiento», «Dictar movimiento» y «Cerrar registro», el cierre sin guardar y la navegación por Movimientos, el gasto «Taxi al trabajo», Reportes y el regreso a Inicio. El foco volvió al botón central. En una apertura posterior del formulario se guardó otro gasto ficticio por S/ 3,50 con el título «Transporte». El total de S/ 7 correspondía a dos registros diferentes. La prueba de la notificación ya había terminado con una sola operación.

Se aprobaron 22 casos instrumentados distintos en el teléfono contando las repeticiones exitosas, además del recorrido manual con TalkBack. Al cierre, Android confirmó que TalkBack y la exploración táctil estaban desactivados como al inicio. No quedaban avisos de la prueba. Se retiraron ambos paquetes temporales con sus datos. La aplicación personal siguió en 0.3.4 con la misma marca de última actualización.

### Procedimiento para las pruebas con una persona

La exploración táctil automatizada no comprueba la locución de TalkBack. Las frases inyectadas no atraviesan el micrófono ni el reconocedor. No se reutiliza la prueba de voz de 0.3.5 como evidencia de esta entrega.

En un dispositivo de prueba, usar solo `com.grafito.finanzas.validation` con datos ficticios. Revisar la secuencia de foco, anuncios y retorno tras cerrar Registro, Movimientos y Reportes con TalkBack. Para voz, elegir «Solo en el teléfono» y verificar estos casos por separado.

| Caso | Resultado esperado |
| --- | --- |
| `manualVoiceOnDevice` con `manualVoice=expense` | Taxi por S/ 15 en Efectivo con categoría Transporte. |
| `twoExpensesByRealVoice` con `voicePair=true` | Almuerzo por S/ 15 y pasaje por S/ 3 en Yape tras una revisión conjunta. |
| `askWithRealVoice` con `questionsVoice=true` | S/ 30,50 de gastos de hoy y tres movimientos originales intactos. |
| `liveVoiceOnSimulatedPayment` con `dictado=taxi` | Una sola operación de S/ 3,50 por «Taxi al trabajo» a partir del aviso ficticio. |

## Entrega

[Ficha y ocho recursos visuales](FICHA.md). El AAB sin firma tiene SHA-256 `fde97e02425d28ee632d9d7a9fa13137dc5cc78a4617a983cb6f1bbc248d4872`. Se comprobaron el manifiesto, los 8 permisos, 6 componentes exportados, 119 artefactos del inventario y la correspondencia de la política web con el paquete. El responsable, el contacto, la URL pública y la firma definitiva siguen pendientes.
