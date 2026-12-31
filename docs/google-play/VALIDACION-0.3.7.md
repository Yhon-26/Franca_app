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

## Pruebas físicas posteriores en Redmi 23117RA68G

Android 16 (API 36), compilación 0.3.7 (79) de validación del commit `d972d17`. Datos sintéticos en paquetes separados. Esta ejecución complementa la de emuladores. No es una prueba de distribución desde Play.

### Voz y accesibilidad

Pasaron 14 pruebas de interfaz y accesibilidad, ocho de comandos simulados, disponibilidad de reconocimiento y consentimiento, dos de rendimiento y los cuatro casos de voz real. En total se aprobaron 28 casos instrumentados distintos en el teléfono. Los cuatro dictados completan la cobertura de los 210 casos entre dispositivos, contando las repeticiones exitosas.

Se detectó español local instalado (es-US). Se indicó «Solo en el teléfono» en los cuatro recorridos. No se grabó audio de las sesiones de prueba.

| Prueba | Resultado verificado |
| --- | --- |
| Taxi en efectivo | S/ 15, Transporte, nota con taxi, un solo registro. |
| Almuerzo y pasaje | S/ 15 en Alimentación y S/ 3 en Transporte, ambos en Yape. |
| Consulta de hoy | S/ 30,50, excluyendo la transferencia de S/ 50 y conservando los tres registros. |
| Aviso simulado de Plin | S/ 3,50 en Interbank, Transporte, «Taxi al trabajo». La primera ejecución mostró el importe esperado pero faltó el informe final. La repetición independiente confirmó el destinatario simulado, una sola operación tras 5,5 segundos y la retirada del aviso. |

Las pruebas automáticas cubrieron contraste, tamaño de letra, orientación, controles de edición, reordenamiento sin arrastrar, foco accesible y cierre sin guardar.

Por decisión del usuario quedó pendiente escuchar TalkBack y navegar con el lector en la 0.3.7. El lector y la exploración táctil permanecieron desactivados.

### Rendimiento con el cable conectado

Con 25 000 movimientos se midieron medianas de 38,93 ms para buscar con índice preparado (15 mediciones), 183,50 ms con índice nuevo (5), 543,18 ms al abrir Movimientos (7) y 225,03 ms al buscar en pantalla (7). Con 6000 movimientos, abrir Cuentas tardó 598,77 ms (5).

| Desplazamiento | Fotogramas | Percentil 95 | Fuera de plazo | Informes perdidos |
| --- | ---: | ---: | ---: | ---: |
| Cuentas | 812 | 12,15 ms | 0 | 0 |
| Movimientos | 778 | 15,55 ms | 0 | 0 |

Se observaron 303 244 kB de memoria PSS durante la prueba de historial y 343 993 kB durante la de desplazamiento. Son muestras del proceso instrumentado, no máximos del paquete optimizado. Las dos pruebas duraron 79,681 s. Mientras el teléfono cargaba, la estimación de CPU del identificador de validación creció de 0,766 a 2,63 mAh. Esta diferencia incluye instrumentación y no representa descarga de batería.

### Consumo sin cable

Se repitieron ambas pruebas con la pantalla encendida, sin alimentación externa y sin restablecer las estadísticas del sistema. Pasaron en 78,23 s dentro de una ventana de medición de 82 s. El indicador se mantuvo al 62 % y la temperatura de batería pasó de 35,6 a 35,8 °C.

Android BatteryStats estimó para el identificador de prueba un incremento de unos 7,0 mAh (de 7,70 a 14,7 mAh acumulados). La pantalla atribuida pasó de 0,434 a 5,63 mAh y la CPU de 7,26 a 9,10 mAh. El contador bruto del teléfono pasó de 2510 a 2501. No se usó ese contador como medida exclusiva de la aplicación. Esta carga intensiva incluye la preparación de datos y automatización. No permite estimar autonomía diaria, uso en reposo o consumo de la entrega firmada.

| Acción sin cable | Mediana | Percentil 90 |
| --- | ---: | ---: |
| Leer 25 000 movimientos | 459,30 ms | 516,00 ms |
| Abrir Movimientos | 510,42 ms | 553,59 ms |
| Buscar en pantalla | 219,93 ms | 262,50 ms |
| Cambiar mes del reporte | 336,76 ms | 354,29 ms |

Cuentas registró 782 fotogramas con percentil 95 de 12,67 ms y Movimientos 776 con 15,62 ms. No hubo plazos incumplidos ni informes perdidos en estas muestras.

### Cierre

Se retiraron los dos paquetes de validación y los archivos auxiliares del Redmi. No quedaron avisos de prueba activos. La instalación personal continuó en 0.3.4 con la misma marca de actualización, sin consultar sus movimientos. La rama familiar se mantuvo en `745a017`.

## Alcance pendiente fuera del entorno local

Antes de enviar, ejecutar la matriz en el canal interno con la entrega firmada. Revisar el tratamiento de los SDK y proveedores con conectividad, la instalación desde Play, las migraciones con la firma de distribución y los informes de Play Console. Completar el recorrido con TalkBack cuando se autorice. La evidencia física de la 0.3.6 se conserva en su informe y no se atribuye a la 0.3.7.

Ver [guía de publicación](PUBLICACION.md), [ficha](FICHA.md), [declaraciones](DECLARACIONES.md), [instrucciones de revisión](REVISION.md) y [matriz de pruebas](PRUEBAS.csv).
