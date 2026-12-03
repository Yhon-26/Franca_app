# Identidad de Franca en Android

La referencia de color es la lámina entregada con las tres variantes del logo. El arco y la F conservan la geometría original. El nombre «franca» conserva su trazado en Fraunces 600 y el lema es «Cuentas claras, hogar firme».

| Uso | Fondo | Arco, F y nombre | Nudos |
| --- | --- | --- | --- |
| Bienvenida clara | #FFFFFF | #0A0A0C | #234DF3 |
| Bienvenida oscura | #0A0A0C | #FFFFFF | #234DF3 |
| Icono de Android | #234DF3 | #FFFFFF | #0A0A0C |

El encabezado usa el símbolo y el nombre de la variante elegida en Ajustes. Los huecos alrededor de los nudos son transparentes para que funcionen sobre el fondo de la pantalla. El lanzador mantiene un primer plano centrado para las distintas máscaras de Android. Los iconos temáticos y los avisos usan una silueta de un solo color.

Ejecuta `python branding/generate_franca_assets.py` para regenerar los vectores del símbolo, del lanzador y de los avisos. El script usa la biblioteca estándar de Python. El original vectorial del nombre está en `branding/franca-wordmark.svg` y las fuentes de diseño se conservan en `branding/font-source/`. El script anterior de exportación documenta la paleta histórica de Grafito.

La pantalla de bienvenida se documenta en [SPLASH_ANIMADO.md](SPLASH_ANIMADO.md).
