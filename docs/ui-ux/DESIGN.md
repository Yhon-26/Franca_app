# Identidad de Franca

Base con Manrope local de 500 a 800, símbolo de arco y puntos, azul eléctrico y claro/oscuro manual.
## Dirección elegida

Se compararon tres alternativas en el contexto de saldos, listas largas y formularios. Una libreta monocroma facilita la lectura y la extensión a nuevas pantallas, pero debilita el reconocimiento del azul y la selección. Los bloques de color por producto diferencian cuentas con facilidad, pero compiten con alertas y hacen más costoso mantener ambos temas. Se eligió una libreta con encabezado azul tinta. El arco de la marca identifica saldos en Inicio, planes y consultas. Los números tienen prioridad y las listas usan separadores. Conserva fuentes y vectores locales y evita efectos costosos.

## Contrato Compose

FrancaTheme define fondo #F6F7F9, papel blanco, tinta #101829, acento #234DF3, ingreso #006849, error #BA1537, saldo #112D69. En oscuro se usan fondo #101724, papel #182235, texto #E8EEFF y acento #ABC2FF. Las cuentas tienen tonos identificadores, siempre con nombre. Manrope usa cuerpo 14/20 y auxiliar 13/19 de peso 500, etiquetas 12/16 de 600, acciones 700 y encabezados 17/24 y 26/34 de 800. Los importes adaptan tamaño y usan cifras tabulares.

FrancaTokens concentra márgenes de 20, interior de 16, intervalo de 8, icono de 24, mínimo táctil de 48, acción de 52 y ancho máximo de 620 dp. Ritmo de 4, 8, 12, 16, 20 y 24. Radios de tema de 6 a 18. Divisor de 1 dp y superficie plana. Reservar elevación para elementos superpuestos o arrastre.

| Familia | Comportamiento |
|---|---|
| Botón y teclado | Respuesta de presión, ripple y desactivación durante guardado. Texto para acciones secundarias. |
| Campos y buscador | Etiqueta persistente, foco Material y error debajo del dato. Conservar el borrador tras el fallo. |
| Lista, navegación, filtros y selector | Marcar selección con forma, texto o check y semántica. La fila activa la opción. |
| Hoja y diálogo | Cierre, Atrás y confirmación al sustituir datos. Contenido desplazable con IME. |
| Carga, vacío y aviso | Un estado accesible de espera. Explicar cómo empezar o reintentar. Confirmar solo tras éxito y permitir deshacer cuando proceda. |
## Movimiento

FrancaTiming define 120 ms de respuesta breve, 160 ms para selección, 210 ms para cambiar de pestaña y 240 ms para detalle y progreso. La curva FastOutSlowIn acompaña el desplazamiento. Mantener presiones cortas y reversibles, sin interpolar el valor del dinero. FrancaPages desactiva la transición con animaciones de Android deshabilitadas y quita foco e interacción a la vista que sale. El esqueleto respeta MotionDurationScale. Las hojas conservan la animación de Material. El plazo de deshacer es independiente de los tiempos visuales.

La barra inferior ocupa el ancho del móvil hasta 520 dp. De 320 dp en adelante y con escala de fuente de hasta 1,15 muestra los cuatro nombres. Para escalas mayores usa iconos con descripción accesible y mantiene el título en el contenido. La selección no modifica la geometría. La cabecera muestra solo el símbolo cuando el espacio de marca baja de 110 dp.
