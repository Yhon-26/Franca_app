# Franca 0.3.8 · Ficha de Google Play en español de Perú

**Nombre propuesto** — Franca

**Descripción breve** — Registra tus gastos, organiza tus cuentas y sigue tus metas de ahorro.

## Descripción completa propuesta

¿Cuánto gastaste hoy? ¿Cuánto te queda para la semana? Con Franca puedes anotar tus gastos e ingresos en soles y consultar tus saldos desde el teléfono. Empieza con una cuenta de efectivo y agrega las demás cuando las necesites.

**Organiza tus movimientos**

Registra un pasaje, el pago de un servicio o una venta. Guarda atajos para los gastos que se repiten. Si pasas dinero entre dos de tus cuentas, anótalo como transferencia para mantenerlo separado de tus gastos. Franca lleva el registro y no mueve dinero.

**Consulta tu historial**

Busca por importe, categoría, cuenta o nota. Revisa tus gastos por mes y descubre qué categorías representan una mayor parte de tu presupuesto. Puedes consultar tus registros por escrito o mediante el dictado opcional.

**Planifica con tus propios datos**

Establece un presupuesto, registra deudas, organiza próximos pagos y reserva dinero para tus metas. Los cálculos dependen de los movimientos que registres.

**Elige cómo registrar**

Puedes ingresar cada movimiento manualmente. Si das acceso a las notificaciones, Franca puede detectar avisos compatibles de Yape y Plin de Interbank, incluso en segundo plano. También puedes compartir comprobantes compatibles con la app. Revisa los importes y las categorías antes de confirmar. La disponibilidad depende del formato del aviso o del comprobante.

**Controla tu información**

Usa el registro manual sin conexión y sin crear una cuenta de usuario. Tus movimientos se guardan en una base cifrada en el teléfono. Puedes activar el bloqueo y exportar copias cifradas. Conserva el archivo y la contraseña por separado. El dictado local requiere un idioma compatible. Si eliges el servicio de Android, su proveedor puede recibir audio.

Franca es una herramienta independiente de organización personal. No solicita credenciales bancarias, no concede préstamos y no ejecuta pagos.

## Novedades para el canal de prueba

Al registrar tu primer movimiento verás cómo usar las cuentas y anotar importes en soles. Ajustamos el teclado en pantallas pequeñas y corregimos la lectura de céntimos separados por espacios en comprobantes. Revisa siempre el monto antes de guardar. La ayuda sin conexión explica cómo empezar, registrar transferencias y borrar datos.

## Campos por confirmar

Revisar el nombre y la disponibilidad del identificador antes de registrar la aplicación. Categoría propuesta Finanzas. Seleccionar las etiquetas disponibles en consola. Quedan abiertos el titular, el correo, el sitio de soporte, la URL de privacidad, la audiencia, los territorios y el precio. Este borrador en español de Perú no restringe la distribución a Perú.

Se reutilizan los ocho PNG de la 0.3.6. Las vistas representadas no cambiaron en esta entrega. Confirmar que coincidan con la versión firmada antes de enviarlas.

![Gráfico de funciones de Franca](recursos-0.3.6/grafico.png)

## Texto alternativo y orden sugerido

| Archivo | Texto alternativo |
| --- | --- |
| [Icono](recursos-0.3.6/icono.png) | Arco blanco con la F de Franca y nudos oscuros sobre fondo azul. |
| [Gráfico](recursos-0.3.6/grafico.png) | Franca. Cuentas claras, hogar firme. |
| [01 Inicio](recursos-0.3.6/01-inicio.png) | Saldo total, ingresos, gastos, presupuesto disponible para hoy y atajos. |
| [02 Registro](recursos-0.3.6/02-registro.png) | Registro de un gasto de S/ 19,50 con teclado numérico, categorías y botón de dictado. |
| [03 Reportes](recursos-0.3.6/03-reportes.png) | Balance mensual y distribución de los gastos entre alimentación, servicios y transporte. |
| [04 Historial](recursos-0.3.6/04-historial.png) | Movimientos por día con búsqueda y filtros de fecha, cuenta y tipo. |
| [05 Cuentas](recursos-0.3.6/05-cuentas.png) | Saldos de Yape y efectivo registrados en la app, con accesos al historial y la conciliación. |
| [06 Tema oscuro](recursos-0.3.6/06-oscuro.png) | Vista de Inicio en modo oscuro con el presupuesto diario y los atajos. |

## Cómo reproducir los recursos

Se usaron los vectores y la tipografía de la app y un emulador de teléfono API 34 a 1080 × 1920, 380 dpi. Los importes son ficticios. Antes de enviar, revisar las capturas contra la compilación firmada y las [especificaciones de Google Play](https://support.google.com/googleplay/android-developer/answer/9866151?hl=es).

Usar únicamente un emulador desechable con las dos APK de validación instaladas. El escenario reemplaza los datos de esa variante. Elegir un día posterior al primero del mes para ver el desglose de ayer. Definir `$id` con el número de serie del emulador preparado. Con JDK 21 y ADB en PATH, ejecutar desde la raíz en PowerShell.

```powershell
if ($id -notmatch '^emulator-\d+$') { throw 'Selecciona un emulador de pruebas' }
$pkg = 'com.grafito.finanzas.validation'
$tour = 'com.grafito.finanzas.FinanceUiTest#visualTourWithPopulatedAccountsAndDarkTheme'
adb -s $id shell am instrument -w -e playAssets true -e class $tour "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
$out = New-Item -ItemType Directory -Path "build/play-$([guid]::NewGuid())"
adb -s $id pull "/sdcard/Android/data/$pkg/files" $out.FullName
java scripts/PlayPng.java "$out/files" "$out/png" diseno-inicio diseno-registro diseno-reportes diseno-historial diseno-cuentas diseno-oscuro
```

Confirmar que el recorrido terminó con éxito y revisar cada archivo antes de sustituir los anteriores. El empaquetador verifica dimensiones, tamaño, canal alfa y coincidencia de todos los píxeles con el original. El icono es PNG de 32 bits de 512 × 512. El gráfico es PNG de 24 bits de 1024 × 500. Las seis capturas verticales son PNG de 24 bits sin marcos ni superposiciones.
