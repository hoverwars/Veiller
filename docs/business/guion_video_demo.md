# Guion de video demo de Veiller (≈ 55 s)

**Formato:** vertical 9:16 (grabación de pantalla del teléfono + voz en off), música instrumental suave de fondo, subtítulos en español.
**Duración objetivo:** 55 s (mínimo 30 s, máximo 60 s). **Voz en off:** ≈ 125 palabras, ritmo calmado.
**Idea central:** *“Veiller te avisa cuando algo no está bien, para que no tengas que llamar cada hora.”*

## Qué se muestra y por qué

Se eligió **un solo hilo narrativo** (un problema → el aviso → la acción) en lugar de recorrer pantallas:

1. **El problema emocional** (preocupación del cuidador): conecta con el público antes de enseñar la app.
2. **El inicio del cuidador con el estado de cada paciente y el banner de alerta crítica**: es la propuesta de valor en una sola pantalla.
3. **El detalle de la alerta con acción inmediata** (llamar, marcar como atendida): demuestra que la app *sirve para actuar*.
4. **El círculo de cuidado** (varios cuidadores, roles): es lo que diferencia a Veiller y sustenta el modelo de negocio.
5. **Privacidad y consentimiento del adulto mayor**: da confianza en 4 segundos.

Se dejan fuera (no caben en 1 minuto): histórico, reglas de alerta, suscripción Premium, onboarding completo, invitación por código.

## Guion por escenas

| # | Tiempo | Imagen | Voz en off | Texto en pantalla |
|---|---|---|---|---|
| 1 | 0:00–0:07 | Plano de una persona mirando su teléfono con gesto de preocupación (o animación simple: reloj de pulsera + corazón). Corte a logo Veiller. | «¿Cómo está tu mamá ahora mismo? Llamar cada hora no es vida.» | «¿Cómo está ahora?» → logo **Veiller** |
| 2 | 0:07–0:14 | Teléfono del **adulto mayor** (Rosa): pantalla de inicio con “Reloj conectado” y “Último envío hace 8 min”. Zoom suave al smartwatch en la muñeca. | «Veiller lee los datos de su reloj inteligente, sea cual sea la marca, y los envía de forma segura.» | «Funciona con cualquier reloj · vía Health Connect» |
| 3 | 0:14–0:26 | Teléfono del **cuidador** (Laura): pantalla de inicio. Aparece el **banner rojo** «1 alerta crítica sin atender». Se resalta la tarjeta de Rosa con estado **Alerta** y *128 lpm*; las de Carlos (Normal) y Elena (Sin datos) quedan al lado. | «Todos tus seres queridos en un solo lugar. Y cuando algo se sale de lo normal, Veiller te avisa.» | «Una sola app para todos tus pacientes» |
| 4 | 0:26–0:38 | Toque en el banner → **detalle de la alerta**: «ALERTA CRÍTICA · Rosa Martínez · Frecuencia cardíaca de 128 lpm en reposo», notificados «Laura, Juan». Toque en **Llamar a Rosa**; luego **Marcar como atendida**. | «Un toque para llamarla, o para pedir ayuda. Y todo el círculo ve quién la atendió.» | «Llama · Atiende · Todo el círculo lo sabe» |
| 5 | 0:38–0:46 | Cambio a teléfono de **Juan**: la alerta de Rosa aparece como «Atendida por Laura». Después, pantalla **Mis permisos** de Rosa con los interruptores de consentimiento. | «Familia coordinada. Y ella decide qué datos comparte: su privacidad, siempre primero.» | «Círculo de cuidado · Tú controlas tus datos» |
| 6 | 0:46–0:55 | Pantalla final: logo, lema y la tabla mínima de planes (Gratis: 2 cuidadores · Premium: 8 cuidadores, histórico completo). | «Veiller. Gratis para empezar. Tranquilidad para toda la familia.» | «**Veiller** · Cuidar sin llamar cada hora» |

### Texto completo de la voz en off (≈ 125 palabras)

> ¿Cómo está tu mamá ahora mismo? Llamar cada hora no es vida.
> Veiller lee los datos de su reloj inteligente, sea cual sea la marca, y los envía de forma segura.
> Todos tus seres queridos en un solo lugar. Y cuando algo se sale de lo normal, Veiller te avisa.
> Un toque para llamarla, o para pedir ayuda. Y todo el círculo ve quién la atendió.
> Familia coordinada. Y ella decide qué datos comparte: su privacidad, siempre primero.
> Veiller. Gratis para empezar. Tranquilidad para toda la familia.

## Preparación de la grabación

- **Servidor de desarrollo con datos de demostración** (`docs/dev/demo_data.md`). Contraseña de todas las cuentas: `Veiller-Demo-2026`.
- **Cuentas:** `rosa@veiller.test` (adulto mayor), `laura@veiller.test` y `juan@veiller.test` (cuidadores).
- **La alerta de Rosa** (128 lpm) la abre el servidor al sembrar los datos, que se reconstruyen **cada 15 minutos**: grabar poco después de un reinicio de la API y con la alerta aún sin atender. Si ya está resuelta, reiniciar la API (`docker compose restart api`) restaura el estado.
- **Dos teléfonos** (o grabar la escena 5 en un segundo take): Laura en el primero, Juan y Rosa en el segundo (o cerrar sesión entre tomas).
- Activar el modo «No molestar» y poner la batería al 100 % y la hora a las 9:41 para una barra de estado limpia.
- Grabar con `adb shell screenrecord` o la grabadora de pantalla de Android; resolución 1080×1920.

## Qué **no** prometer en el video (aún no implementado)

- **Notificación push** en el teléfono del cuidador: pendiente de la configuración de Firebase. Si se completa, añadir un plano de la notificación entre las escenas 2 y 3 (+5 s, recortando la escena 1).
- **Ubicación y mapa**, **aviso manual «Avisar a mis cuidadores»** y **pago Premium**: pendientes; no mencionarlos.
- **SpO₂, presión arterial y batería** aparecen vacías con los datos de demostración actuales: no enseñar esas tarjetas de cerca.
- No usar la expresión «detecta emergencias médicas»: Veiller **no es un dispositivo médico**; decir «avisa cuando algo se sale de lo normal».

## Variante de 30 s (si hace falta una versión corta)

Escenas 1 (3 s), 3 (10 s), 4 (10 s) y 6 (5 s). Voz: «¿Cómo está tu mamá? Veiller te avisa cuando algo se sale de lo normal. Un toque para llamarla, y todo el círculo lo sabe. Veiller: cuidar sin llamar cada hora.»
