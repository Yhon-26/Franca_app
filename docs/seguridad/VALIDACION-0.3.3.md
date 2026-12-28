# Franca 0.3.3 (75) · Android Lint y prueba en Redmi

## Resultados locales

Los informes de Android Lint de release y validation pasaron de 29 advertencias por variante a cero errores y cero advertencias. No se añadió ninguna exclusión ni línea base de Lint. Se ejecutaron 127 pruebas unitarias sin fallos ni omisiones. Se compiló el APK de pruebas instrumentadas, sin ejecutar toda esa suite. Persisten avisos de compilación de Kotlin y de compatibilidad futura de Gradle.

- Se actualizó el objetivo a API 37, manteniendo el mínimo en 26. Se actualizaron AndroidX, Play Services Basement y SQLCipher. La segunda pasada incorporó las versiones de Fragment, Loader, Activity y Lifecycle detectadas al actualizar el catálogo de Lint.
- La comprobación del manifiesto verificó ocho permisos y seis componentes exportados. El inventario contiene 119 artefactos únicos. Lifecycle conserva la implementación Android y dejó de incluir el artefacto genérico de ViewModel.
- Se separaron los recursos de widgets de API 31, se aplicaron los iconos mediante RemoteViews, se declaró soporte RTL y se movieron los iconos adaptativos al directorio base. Se conservaron los trazos del vector, separados en grupos. Se retiraron una fuente y dos cadenas sin referencias. Se corrigieron el orden de Modifier y siete usos de extensiones Kotlin.
- Se generaron APK y AAB de publicación. Pasaron zipalign y la comprobación de ocho bibliotecas nativas de 64 bits para páginas de 16 KB.

## Prueba física con datos simulados

Redmi con Android API 36. El paquete com.grafito.finanzas.play estaba libre. Se instaló la compilación release con firma local de prueba y se actualizó únicamente ese paquete tras contrastar su SHA-256. Ambas compilaciones eran 0.3.3. La prueba no constituye una migración desde la edición personal.

1. Se registró un ingreso de S/ 55 en Efectivo y se compartió una constancia de texto ficticia por S/ 12,50. Se seleccionó la cuenta y se confirmó el gasto. El saldo fue S/ 42,50.
2. Se rechazó la misma constancia antes y después de actualizar. Inicio, Movimientos, Cuentas y Reportes conservaron las cifras. Se abrió la política desde Ajustes y Privacidad.
3. En la compilación final se registró otro gasto de S/ 5. Reportes mostró S/ 17,50 de gastos. Tras detener y reabrir la edición pública, Inicio mostró S/ 37,50 de saldo.
4. Se verificó la huella instalada y se desinstaló la edición de prueba. Solo quedó el paquete personal, con el mismo código 72 y fecha de actualización. No se abrió ni se leyó su base de datos.

No se probaron widgets en el escritorio del usuario, servicios de voz o avisos bancarios reales, ni la distribución desde Play. El contacto de privacidad sigue pendiente.

## Huellas SHA-256

- APK de prueba final instalado y retirado — AB7F07D6249326757FC206C1BDCC17E85B77AFF25A29AE680343AFF31F37C21A
- AAB sin firma de distribución — F4A200CE5804E15B0314A65C9099782546819918463A5ED4FB49C5B91FF4D82F
