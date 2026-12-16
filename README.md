# Despertador ⏰

App de Android personal: una alarma que **sí suena** y que **solo se apaga si completas un reto**.

## Qué hace

- **Suena siempre**: usa `setAlarmClock` (el mismo mecanismo que el reloj del sistema), así que ignora el ahorro de batería y el modo Doze. Pone el volumen de alarma al nivel que elijas en la app (100% por defecto) y lo vuelve a subir cada 2 s si lo bajas. Vibra a la vez.
- **Sin botón de apagar ni posponer**: la pantalla de la alarma aparece aunque el teléfono esté bloqueado; "atrás" y los botones de volumen no hacen nada. Si sales con "inicio", sigue sonando y la notificación te lleva de vuelta al reto.
- **Retos** (se eligen por alarma):
  - **Matemáticas**: 3 operaciones tipo `17 × 8 + 46`. Si fallas, cambia la operación.
  - **Agitar**: agitar el teléfono 40 veces.
  - **Escribir**: copiar una frase a mano (no se puede pegar).
  - **Combo**: los tres seguidos.
- Alarmas de una vez o repetidas por días (L M X J V S D).
- Se vuelven a programar solas tras reiniciar el teléfono o cambiar la hora.
- Por seguridad, si nadie la apaga, deja de sonar a los 30 minutos.

## Instalar

1. Ve a la pestaña **Actions** del repositorio, abre la última ejecución de "Compilar APK" y descarga el artefacto `Despertador-apk` (o, cuando esté en `main`, ve a **Releases → latest → Despertador.apk** desde el teléfono).
2. Abre el APK en el teléfono y permite "instalar apps de fuentes desconocidas".
3. Abre la app y pulsa **Arreglar** en cada aviso amarillo (notificaciones, pantalla completa, batería). Es importante para que suene con el teléfono bloqueado.
4. Usa **Probar alarma ahora** para comprobar que todo funciona.

Requiere Android 8.1 o superior.

## Compilar en tu computador

Con Android Studio, abre la carpeta y dale a ▶. O por terminal: `./gradlew assembleDebug`.

El APK se firma con `app/debug.keystore` (una clave de depuración fija, sin valor secreto) para que cada versión nueva se instale encima de la anterior sin borrar tus alarmas.
