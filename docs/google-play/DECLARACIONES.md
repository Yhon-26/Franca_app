# Franca · Declaraciones para Play Console

Versión 0.3.10 (82) · borrador para revisión del titular. No se ha enviado ningún formulario. Usar solo la edición pública y revisar todas las versiones activas al enviar.

## Identidad del editor y clasificación

Franca organiza finanzas personales en el dispositivo. Permite registrar ingresos, gastos, deudas, presupuestos, transferencias entre registros propios y metas. No inicia transferencias bancarias, custodia dinero, otorga créditos, abre cuentas bancarias ni intermedia inversiones. Los saldos los mantiene la persona. Los avisos sugieren operaciones y se revisan en la app.

Google incluye la gestión del dinero en su [política financiera](https://support.google.com/googleplay/android-developer/answer/9876821?hl=es) y exige una [cuenta de organización](https://support.google.com/googleplay/android-developer/answer/13634885?hl=es) para los servicios financieros cubiertos. No se ha confirmado una excepción para este producto. Antes de elegir el editor, presentar a soporte la descripción anterior y pedir clasificación de una app de presupuesto local con lectura opcional de avisos. Si corresponde organización, verificar entidad y D‑U‑N‑S. Mantener el nombre y contacto del editor idénticos en ficha, política y consola.

Para la [declaración financiera](https://support.google.com/googleplay/android-developer/answer/13849271?hl=es), revisar la opción «Otros» si el formulario no incluye gestión de presupuesto. Explicar la función con el primer párrafo. No presentar el registro de una transferencia como un servicio de envío de dinero. Revisar si cualquier nueva función propone asesoramiento personalizado antes de clasificarla. No afirmar que la aplicación carece de funciones financieras.

## Seguridad de los datos

La [guía de Google](https://support.google.com/googleplay/android-developer/answer/10787469?hl=es) distingue procesamiento local, transmisión fuera del dispositivo y transferencia a terceros. El formulario puede quedar exento mientras la aplicación esté exclusivamente en pruebas internas. Prepararlo antes de ampliar la distribución. No responder globalmente que no se recopila información basándose solo en la ausencia de INTERNET.

| Datos y finalidad | Activación y destino | Respuesta propuesta y comprobación pendiente |
|---|---|---|
| Información financiera e historial de compras | La persona introduce o confirma movimientos. Base local cifrada con SQLCipher. | El tratamiento exclusivamente local queda fuera de la recopilación declarable. Comprobar por separado exportaciones y voz. |
| Datos de notificaciones, nombres y referencias de contraparte | Opcional. Android concede acceso amplio. Se filtran paquetes de Yape e Interbank antes de leer los textos. Las sugerencias se procesan en el dispositivo. | Confirmar que no salen textos ni identificadores. Tras desactivar se rechazan capturas en curso. La revocación del permiso de Android es independiente. |
| Fotos, documentos y texto compartido | El usuario envía una imagen, PDF o texto. El reconocimiento se realiza localmente. | Distinguir el contenido original de los datos de diagnóstico de ML Kit. Probar archivos inválidos, cancelación y confirmación. |
| Voz y transcripciones | Opcional. Se solicita permiso para el micrófono. La persona puede limitarse al reconocimiento local. Si elige el servicio del sistema, su proveedor puede procesar audio fuera del equipo. | Comprobar quién recibe y controla la operación en los dispositivos admitidos. Documentar cualquier transmisión atribuible a la app y si es efímera. No afirmar que todo dictado es sin conexión. |
| Archivos de copia y datos seleccionados | Exportación cifrada manual mediante el selector de Android. El destino puede ser un proveedor externo. | Revisar la excepción de acción específica iniciada por el usuario. Borrar una copia externa depende de su dueño. |
| Diagnóstico, identificadores y actividad técnica | ML Kit Text Recognition 16.0.1 y componentes de Google. | Pendiente de contrastar con los avisos del SDK en Play Console y el tráfico de la versión distribuida. Si se transmiten, identificar finalidades, obligatoriedad, cifrado y destinatario según las prácticas efectivas. |
| Autenticación | Android gestiona el bloqueo. Franca recibe el resultado. | No recibe plantillas biométricas. Comprobar que el bloqueo oculte importes en avisos y widgets. |
| Ayuda y enlaces externos | Texto de soporte dentro de la app. Con los datos definitivos, un toque abre el navegador o el redactor de correo sin adjuntos ni información financiera prellenada. | No hay envío automático. Verificar el proveedor web, sus registros y el tratamiento de los correos antes de activar los enlaces. |

**SDK revisados.** El [inventario](../seguridad/play-runtime.sha256) contiene ML Kit Common 18.11.0, Vision Common 17.3.0, Text Recognition Bundled Common 17.0.0, componentes de Play Services, DataTransport, Firebase Components y Encoders. Su presencia no acredita que se transmita un comprobante ni que se utilice Firebase Analytics. Google describe [diagnósticos de ML Kit](https://developers.google.com/ml-kit/android-data-disclosure) que incluyen modelo del dispositivo, versiones, identificadores, métricas, configuración y errores. En una compilación distribuida por Play, observar un arranque limpio y otro con OCR y voz opcional, con documentos sintéticos. Separar tráfico del UID de Franca y proveedores del sistema. Archivar resultados sin datos personales. Revisar las alertas del SDK y avisos de vulnerabilidades antes de enviar.

**Retención y eliminación.** Las sugerencias vencidas se depuran cuando vuelve a ejecutarse la aplicación. Los movimientos se conservan hasta borrarlos o restaurar una copia. La política explica cómo borrar los datos de la edición correcta. Franca no crea perfiles remotos. Si se incorpora registro de usuarios, volver a revisar los requisitos de eliminación de cuentas. Ver [Datos de usuario](https://support.google.com/googleplay/android-developer/answer/10144311?hl=es).

## Evidencia de la candidata 0.3.10

Se revisaron las 119 coordenadas de la edición pública mediante OSV y se verificó el inventario SHA-256. El análisis de registros directos del código principal solo admite un aviso genérico de actualización de widgets. Este control no inspecciona todas las rutas de error ni el código interno de proveedores. Consultar el alcance de la observación de tráfico en [el informe de pruebas](VALIDACION-0.3.10.md). La decisión sobre diagnósticos de Google, reconocimiento externo y proveedores de copias permanece pendiente de la prueba distribuida y del titular.

## Contenido de la aplicación

| Campo | Propuesta sin enviar |
|---|---|
| Categoría | Finanzas |
| Anuncios | No se identificó publicidad en esta versión. Verificar al enviar. |
| Acceso | Funciones principales sin inicio de sesión. Las opciones de voz, avisos y bloqueo necesitan configuración local. Adjuntar la [guía de revisión](REVISION.md). |
| Público | Proponer adultos si coincide con el público real. El titular debe confirmar las edades. |
| Clasificación | Completar el cuestionario IARC con el contenido real. No anticipar el resultado. |
| Privacidad y soporte | Pendientes el responsable, correo y URL pública estable. El HTML local no es una URL pública. |
| Países y precio | Decisión del editor. Revisar las obligaciones aplicables a cada mercado seleccionado. |

Ver [preparación de la revisión](https://support.google.com/googleplay/android-developer/answer/9859455?hl=es). Si Google permite cuenta personal y fue creada después del 13 de noviembre de 2023, planificar [prueba cerrada](https://support.google.com/googleplay/android-developer/answer/14151465?hl=es) con al menos 12 participantes inscritos durante 14 días continuos antes de solicitar producción. Conservar observaciones reales y los cambios que motivaron.
