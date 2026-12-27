# Registro de pruebas

Base 065291a. assembleValidation offline correcto. AVD aislado API 34, 720 × 1520, densidad 320. Paquete com.grafito.finanzas.validation sin datos personales.
## Primera pasada

Compilación intermedia detectó una referencia implícita a maxWidth dentro de Row. Se corrigió indicando el ámbito de BoxWithConstraints. Gradle offline completó assembleValidation, assembleValidationAndroidTest y testValidationUnitTest. XML de JUnit con 127 casos, sin fallos, errores ni omitidos. Tras corregir el paso del selector de clases a ADB en PowerShell, AndroidJUnitRunner completó 17 de 17 pruebas en 87,289 s.

- FinanceUiTest cubrió recorrido con datos y tema oscuro, borrador y navegación tras recreación, inversión de transición.
- ReadableFinanceUiTest cubrió 11 casos de contraste, texto grande, importes, carga accesible, filtros, reportes, revisión de voz simulada, teclado, guardado y transferencia fallida.
- CalendarTest.visual, SavingsTest.creation y DebtTest.creationFromWallet cubrieron vistas, edición y teclado.
- Capturas inspeccionadas de 320, 360, 393, 412 y 480 dp. A 320 cabe la navegación con nombres, pero el formulario necesita desplazamiento. Primer intento de cambiar la escala por lotes inválido, descartado. La leyenda del calendario quedaba parcialmente fuera de pantalla y el nombre Violeta ya no correspondía a la muestra. Pendiente de corrección en ciclo 1.
## Ciclo 1

Gradle compiló las dos APK y ejecutó de nuevo las unitarias. Lint de validation terminó con 0 errores y 34 avisos. Primera ejecución ampliada de 23 instrumentadas con 21 éxitos. La prueba del historial de Plin intentó desplazarse a un nodo aún no compuesto y la del abono parcial no encontró el texto del importe restante dentro del tiempo. Se conservaron las aserciones de importes y de historial.

Se inspeccionaron ocho subpáginas de Ajustes, Yape recibido y enviado, selector y pie con teclado, conciliación, centro financiero, preguntas y resultado, metas, menú rápido y editor de evento. Con escala real 1,3 a 320 y 1,6 a 360 se observó que el monto diario podía separarse del símbolo. Se dividió etiqueta y valor en dos elementos de una fila adaptable.
## Ciclo 2

En una tanda de 18 casos se aprobaron 16. El calendario ya muestra los marcadores y el resultado del abono. Se verificaron también el retorno a Cuentas después de recrear la actividad, el cierre de Ajustes, las secciones individuales, la navegación, la marca en ambos temas y el teclado. La lista desplazó correctamente a Plin, pero al seleccionar la cuenta el retorno automático al carrusel volvió a sacar esa fila de la composición antes de comprobarla. La prueba de altura del saldo detectó una regresión al aumentar el área del botón de visibilidad y las acciones del widget rápido.
## Ciclo 3 y evidencias

- 13 de 13 casos aprobados en la última ejecución de AndroidJUnitRunner (105,292 s), incluidos los seis de widgets, la selección de Plin y el abono con S/ 49.90 restantes. Los cuatro lotes suman [46 casos distintos](casos-android.txt) con última ejecución favorable. No se ejecutó la suite instrumentada completa sobre la última APK.
- Los 26 XML de testValidationUnitTest contienen 127 pruebas aprobadas, cero omitidas. assembleValidation, assembleValidationAndroidTest y assembleDebug completados sin conexión. El APK de pruebas usa com.grafito.finanzas.validation. La versión y la firma de distribución no cambiaron.
- Android 14 en AVD nuevo. Se probaron desplazamientos, teclado numérico, teclado del sistema, orientación horizontal simulada por prueba, apertura de filtros, navegación, recreación, selección, fallo de guardado, restauración de copia ficticia, tema oscuro y deshacer. Se verificó el estado de Inicio con la escala de animador en cero, sin medir tiempos de fotogramas. UI Automator mostró 104 × 104 px en el botón central y 96 × 96 px en los iconos superiores a densidad 2.
- La matriz de anchos fue por muestreo. Se inspeccionaron Inicio en los cinco anchos, Cuentas en 320, 360 y 393, Reportes en 320, 360, 412 y 480, Movimientos y registro en 320 y 360. Escala 1,3 en 320 y 1,6 en 360. No todas las combinaciones se repitieron en cada ciclo. A 320 dp caben seis columnas completas del calendario y parte de la séptima. Se verificó mediante gesto que se alcanza el lunes sin cambiar el mes y que se puede revelar Saldo. Con texto grande, Conciliar se alcanza desplazando la lista.
- Se borraron únicamente los datos de prueba creados en el paquete validation del AVD nuevo para repetir la comparación sin movimientos. Se restablecieron la resolución y las escalas del emulador.

## Galería

[Comparación por pares](capturas/pares.png) con original a la izquierda de cada cambio. Las filas muestran Inicio y Movimientos, Cuentas y Reportes, Ajustes y Registrar. Las imágenes individuales con prefijos antes- y despues- están [en capturas](capturas/).

[Recorrido con datos simulados](capturas/diseno-grid.png) · [Modo oscuro y voz simulada](capturas/voces.png) · [Ajustes](capturas/ajustes.png) · [Calendario](capturas/calendario.png) · [Yape y teclado](capturas/pagos.png) · [Pantalla pequeña y gestos](capturas/gestos.png) · [Personalización y texto grande](capturas/extra.png). Las capturas de diagnóstico intermedias pueden incluir detalles corregidos después.

## Límites de la revisión inicial

No se probaron el teléfono físico, TalkBack con lector activo, dictado acústico real, pagos, banca, Gmail, lanzamiento de widgets en un escritorio real, todas las notificaciones ni recepción de archivos desde aplicaciones externas. No se midieron batería, rendimiento sostenido ni sesiones largas. No hay una captura independiente de cada variante de diálogo, error o permiso. No se distribuyó la aplicación.
## Compilación y análisis estático finales

La ejecución conjunta de lintValidation y assembleDebug encontró un archivo generado por KSP ausente durante el análisis de las pruebas. Al separar las tareas, assembleDebug terminó correctamente en 72 s y lintValidation en 28 s con **0 errores y 27 advertencias**. Se mantienen avisos de versión y compatibilidad, atributos de widgets, recursos no usados, ruta vectorial larga, recomendaciones KTX, firma de Modifier y configuración RTL. No se cambiaron dependencias ni el SDK para ocultarlos. git diff --check sin incidencias.

[Desglose, presupuesto diario, nuevo atajo, alta de cuenta, selector de mes y presupuesto mensual](capturas/mas.png). Se descartó una primera serie que salió de la aplicación y se repitió la captura.

Los widgets se inspeccionaron a partir de las vistas RemoteViews renderizadas por WidgetTest. [Saldo](capturas/widget-0-false.png) · [Acciones](capturas/widget-1-false.png) · [Presupuesto](capturas/widget-2-false.png) · [Bloqueado](capturas/widget-2-true.png).

## Revisión posterior en Redmi con Android 16

Se corrigieron la indicación duplicada de permisos de los resúmenes, la paleta de Reportes, la disposición de los selectores y la carga inicial de historiales pequeños. Pasaron 127 pruebas unitarias y 40 casos en una instalación aislada con datos simulados. Los dos casos que habían agotado el tiempo en la primera revisión, centro financiero y edición de metas, pasaron sin reintentos. No se determinó la causa de aquellas demoras.

Con 120 cuentas y 6 000 movimientos ficticios, el percentil 95 fue de 12,83 ms en Cuentas y 17,68 ms en Movimientos. FrameMetrics no registró plazos incumplidos durante esos desplazamientos. En la edición personal se recorrieron las cuatro pestañas sin editar registros. Android informó de 4 cuadros tardíos sobre 412 en esa muestra breve. La edición familiar quedó fuera de la prueba.
