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

### Pruebas que requieren una persona y un dispositivo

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
