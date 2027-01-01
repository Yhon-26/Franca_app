# Guía de revisión · Franca 0.3.10

Texto propuesto para el equipo de revisión de Google Play. Verificar las etiquetas contra la compilación que se envíe.

## Acceso

Franca es una herramienta de registro de finanzas personales. Funciona sin cuenta de usuario ni inicio de sesión. No solicita credenciales bancarias. Los movimientos se anotan localmente. La app no ejecuta pagos ni mueve dinero. El registro manual funciona sin micrófono, acceso a notificaciones ni biometría. No hay que abrir aplicaciones bancarias para probarlo.

## Recorrido con datos ficticios

1. Al abrir Franca, si aparece Registrar, elige Ingreso, indica 55 y guarda en Efectivo. Si aparece Inicio, usa el botón central para abrir el registro.
2. Registra un gasto de 12,50 en Efectivo. Comprueba S/ 42,50 en Inicio, los dos registros en Movimientos y los totales en Reportes. Estas cifras suponen una instalación vacía.
3. En el registro, toca el micrófono. Revisa la explicación. Puedes cancelar y continuar manualmente. Para probarlo elige Solo en el teléfono y concede acceso al micrófono. Con un modelo de español instalado, di «Gasté quince soles en taxi en efectivo». Revisa el texto y el importe antes de guardar. Si no hay modelo local, la app ofrece reintentar o cancelar. La opción de servicio del sistema es voluntaria y su proveedor puede recibir audio.
4. Abre Ajustes, Yape y Plin, Leer notificaciones. Revisa el aviso de acceso y pulsa Seguir a mano para rechazarlo. Si decides activar la detección, confirma primero en Franca y concede el acceso especial en Android. El permiso para mostrar alertas es independiente. Franca filtra avisos de Yape e Interbank para proponer registros, incluso en segundo plano. Desactiva el lector en Franca y revoca su acceso en Android al terminar.
5. En Ajustes, BCP, revisa cómo compartir un comprobante. Para probar sin banco, comparte texto ficticio desde otra aplicación mediante el menú Compartir de Android. Usa «Constancia BCP» y «Monto transferido S/ 30.00» en dos líneas. Comprueba la propuesta, selecciona la cuenta si es necesario y cancela. No se debe añadir un gasto al cancelar. La edición de Play no conecta con Gmail.
6. En Ajustes → Privacidad abre la política y Ayuda y soporte sin conexión. El bloqueo opcional usa la autenticación del dispositivo. Para probar widgets, agrega uno desde el selector de Android en un equipo de pruebas. Comprueba la ocultación de importes con el bloqueo activo.
7. En Ajustes, Copias de seguridad se puede crear una copia cifrada con una contraseña elegida por quien prueba. Restaura únicamente en otra instalación de prueba vacía. No reemplaces registros personales para hacer esta comprobación.

## Límites y soporte

Los avisos reales dependen de la aplicación emisora y del acceso especial de Android. No se necesitan transferencias reales. No proporcionar contraseñas de otras aplicaciones al equipo de revisión. Si Play Console solicita una demostración, usar un dispositivo de pruebas y datos sintéticos, sin información bancaria ni códigos de verificación reales.
