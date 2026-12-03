# Franca

**Cuentas claras, hogar firme.** Franca es una app Android para registrar gastos, ingresos y transferencias en soles, consultar saldos y entender en qué se va tu dinero.

## Capturas

<p>
  <img src="docs/capturas/inicio.png" alt="Inicio de Franca con saldos, avisos y atajos" width="245">
  <img src="docs/capturas/inicio-oscuro.png" alt="Inicio de Franca en modo oscuro" width="245">
  <img src="docs/capturas/reportes.png" alt="Reportes con gastos por categoría y comparación mensual" width="245">
</p>

Capturas del emulador con datos de prueba.

## En la app

- **Inicio** reúne el saldo general, el desglose por cuenta, los atajos y los avisos por revisar.
- **Registrar**, al centro de la navegación, abre el formulario de gasto o ingreso. Puedes elegir una categoría frecuente, añadir una nota o guardar el gasto como atajo.
- **Movimientos** permite buscar por importe, cuenta, categoría o concepto y filtrar por tipo y fecha.
- **Cuentas** reúne tus saldos y permite registrar transferencias entre cuentas.
- **Reportes** compara gastos entre meses y muestra la distribución por categoría y por semana. Puedes fijar un presupuesto de gasto para cada mes.
- **Ajustes** reúne la configuración de lectores, copias de seguridad y bloqueo. Franca abre en claro con blanco y azul eléctrico. Puedes activar el modo oscuro en **Ajustes → Apariencia**.

## Avisos de pago

Franca puede preparar movimientos a partir de avisos de Yape recibido y confirmaciones compatibles de Yape enviado. Revisa el monto y la cuenta antes de guardar. Puedes configurar Yape desde Inicio y seguir la [guía de prueba en Android](PRUEBA_YAPE.md).

El lector en pantalla de BCP sigue en pruebas en equipos físicos. El respaldo opcional por Gmail consulta correos compatibles de pagos salientes. Puedes usar **Buscar ahora** desde su configuración. Las consultas automáticas son periódicas y Android puede retrasarlas.

## Privacidad y copias

Franca cifra su base de datos en el teléfono. En **Ajustes → Privacidad** puedes activar el bloqueo de la app con el PIN, patrón, contraseña o biometría compatible que configures en Android.

Genera una copia desde **Ajustes → Copias de seguridad** para trasladar tus cuentas, movimientos, categorías, atajos y presupuestos. Guarda el archivo fuera del almacenamiento de la app y conserva su contraseña. La restauración reemplaza el historial. Desinstalar Franca borra su base local.

## Probar y desarrollar

- [Versión piloto publicada](https://github.com/Yhon-26/Franca_app/releases/tag/v0.2.24)
- [Guía de compilación, pruebas, firma y configuración de Gmail](docs/desarrollo-android.md)
