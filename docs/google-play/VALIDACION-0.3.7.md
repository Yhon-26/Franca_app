# Franca 0.3.7 (79) · Evidencia local

**Decisión actual** — conservar como candidata de revisión. El titular, el tipo de cuenta, la identidad definitiva, el contacto, las URL, el precio, la audiencia, los países y la firma de carga siguen abiertos. No hay una publicación en Play ni un informe oficial previo al lanzamiento en esta revisión.

## Identidad y artefactos

- Rama `preparar-publicacion-google-play`. Referencia inicial `3dc0293`. La versión familiar está separada en `745a017`.
- Nombre Franca. Aplicación pública provisional `com.grafito.finanzas.play`. API mínima 26 y objetivo 37. La compilación de publicación aplica reducción de código y recursos. Se comprobaron el nombre, el sufijo, los permisos y los marcadores conocidos de las otras ediciones. No se alteraron versiones instaladas en teléfonos físicos.
- Entrada de actualización 0.3.6 (78) con SHA-256 `fde97e02425d28ee632d9d7a9fa13137dc5cc78a4617a983cb6f1bbc248d4872`.
- AAB público 0.3.7 (79) sin firma con SHA-256 `c60caacfab6cb67c58f9463f7dbd4925d35ebc194ab826c65dd00e2b41b0492e`. Validación estructural con bundletool 1.18.3. APK de publicación verificado con zipalign y ocho bibliotecas nativas de 64 bits compatibles con páginas de 16 KB.

## Privacidad y controles de salida

El manifiesto consolidado excluye INTERNET. Coincidieron los 8 permisos, 6 componentes exportados y los 119 artefactos de ejecución del inventario. La ayuda y la política integradas coinciden con las páginas locales. El borrador mantiene los enlaces externos ocultos. La prueba de interfaz abre ambos documentos y alcanza la última sección. Queda por comprobar la navegación externa con los destinos definitivos.

Se revisó el consentimiento previo a la lectura de notificaciones. El texto advierte del alcance de Android, los emisores filtrados, el segundo plano, la retención y la revocación. La elección de dictado se limita a una operación. El reconocimiento local no deriva al proveedor del sistema cuando se rechaza esa opción. El registro manual sigue disponible. El emulador seleccionó el módulo local de OCR latino de ML Kit con la red desactivada. Esta observación no resuelve si se transmiten diagnósticos cuando hay conexión.

El control de firma se detuvo por falta de confirmación del paquete y, en una segunda prueba de formato con el identificador provisional, por la política en borrador. El verificador rechazó el AAB anterior. Los cinco casos automatizados de prepublicación comprueban formato, identificador, borrador, enlaces y correo. No se generaron credenciales de producción ni se firmó el AAB. Los APK derivados para pruebas locales utilizan exclusivamente el certificado de depuración.

## Pruebas ejecutadas

Compilación Gradle sin conexión con avisos tratados como errores, 151 tareas, 135 pruebas unitarias aprobadas y Android Lint sin incidencias en release y validation. Las pruebas instrumentadas se ejecutaron en validation con datos ficticios. Se dividieron en dos grupos de 82 y 128 casos en emuladores API 34 y 37. Al contar una sola vez cada caso y sumar repeticiones y pruebas opcionales, pasaron 206 de 210. Los cuatro restantes requieren voz real para un gasto, dos gastos, una consulta y un aviso de pago.

Dos selectores de porcentajes fallaron por espacios de formato regional. Se ajustaron las expectativas y se repitieron los dos casos con éxito. La primera lectura de imagen superó el tiempo de espera en API 37. Pasó en API 34 y en la repetición de API 37. Conviene vigilar la primera carga del OCR. Se repitieron pruebas concretas tras los ajustes, sin ejecutar los 210 casos de nuevo.

En API 34 se comprobó la migración de una base sintética del esquema 11, el respaldo, la reapertura y la selección de un CSV desde el selector de archivos de Android. Las pruebas de historial con 25 000 movimientos y desplazamiento con 6000 pasaron. La mediana de apertura del historial fue 1241 ms. El percentil 95 por fotograma al desplazar cuentas e historial fue de 51 y 71 ms respectivamente, con 67 de 340 y 93 de 265 fotogramas fuera de plazo. La emulación gráfica por software limita la interpretación. Repetir en equipo físico antes de valorar la fluidez.

## Aplicación pública optimizada en emuladores

- API 26, Android 8. Instalación limpia y arranque con cuatro APK. Se abrió el aviso de voz y se volvió al registro manual con Atrás sin conceder acceso. El sistema virtual registró errores de arranque y rechazó la orden de desactivar Wi-Fi, por lo que esta prueba cubre compatibilidad básica y no certifica aislamiento de red en API 26.
- API 34, Android 14. Se instaló la 0.3.6 y se actualizó a 0.3.7 mediante cuatro APK derivados de cada AAB. Con micrófono y notificaciones sin conceder, el gasto de S/ 55 y el saldo de −S/ 55 sobrevivieron a la actualización y al cierre forzado. Al simular el aviso de almacenamiento bajo se registraron S/ 5 adicionales y se verificó el saldo de −S/ 60. Se restableció la señal. Queda por comprobar el agotamiento efectivo de espacio.
- Perfil de tableta simulado en API 34, 1200 × 1600, 240 dpi y texto al 130 %. En Inicio y Registro los controles eran legibles. Memoria PSS observada de 45 555 kB en Inicio y 50 692 kB en Registro en el perfil ampliado. Los cuatro APK instalados sumaron 20 704 700 bytes. Las muestras de batería del emulador no permitieron estimar consumo real.
- API 37, Android 17. Instalación limpia desde el AAB en un sistema con páginas de 16 384 bytes. Arranque correcto y controles del registro manual disponibles.

## Alcance pendiente fuera del entorno local

Antes de enviar, ejecutar la matriz en el canal interno con la entrega firmada. Revisar el tratamiento de los SDK y proveedores con conectividad, la instalación desde Play, las migraciones con la firma de distribución y los informes de Play Console. Repetir el dictado con micrófono y TalkBack en equipo físico cuando se autorice. La evidencia física de la 0.3.6 se conserva en su informe y no se atribuye a la 0.3.7.

Ver [guía de publicación](PUBLICACION.md), [ficha](FICHA.md), [declaraciones](DECLARACIONES.md), [instrucciones de revisión](REVISION.md) y [matriz de pruebas](PRUEBAS.csv).
