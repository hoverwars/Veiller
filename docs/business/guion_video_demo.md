# Guion de video demo de Veiller, versión 2 (≈ 58 s)

**Formato:** vertical 9:16 (grabación de pantalla del teléfono + voz en off), música instrumental suave, subtítulos en español.
**Duración objetivo:** 58 s (mínimo 30 s, máximo 60 s). **Voz en off:** ≈ 135 palabras, ritmo calmado.
**Idea central:** *«Veiller te avisa cuando algo no está bien, y te dice dónde está y qué hacer.»*

## Qué cambia respecto a la versión 1

Con las funciones nuevas la historia pasa de «aviso → llamada» a **«aviso → saber dónde está → actuar → toda la familia coordinada»**:

- **Ubicación en mapa** (OpenStreetMap) con zona habitual y alerta de salida de zona: es lo más visual y lo que más emociona.
- **Botón «Avisar a mis cuidadores»** del adulto mayor: muestra que la app también protege cuando *ella* pide ayuda.
- **Análisis del día** («FC en reposo 8 % más alta que su promedio de 7 días»): el valor de «no tienes que mirar cifras».
- **Premium** con pago simulado (solo en la escena final, rápido): sostiene el modelo de negocio.

Se dejan fuera: reglas de alerta, histórico/PDF, periodo de gracia, onboarding e invitación por código.

## Guion por escenas

| # | Tiempo | Imagen | Voz en off | Texto en pantalla |
|---|---|---|---|---|
| 1 | 0:00–0:06 | Persona mirando su teléfono con gesto de preocupación. Corte a logo Veiller. | «¿Cómo está tu mamá ahora mismo? Llamar cada hora no es vida.» | «¿Cómo está ahora?» → **Veiller** |
| 2 | 0:06–0:13 | Teléfono de **Rosa**: «Reloj conectado · Último envío hace 8 min». Después toca **Avisar a mis cuidadores** y confirma. | «Veiller lee los datos de su reloj y los envía de forma segura. Y si ella necesita ayuda, un botón avisa a su familia.» | «Cualquier reloj · Health Connect» → «Un botón, toda la familia» |
| 3 | 0:13–0:23 | Teléfono de **Laura**: banner rojo «1 alerta crítica sin atender». Tarjetas: Rosa **Alerta** (128 lpm), Carlos **Normal**, Elena **Sin datos**. Entrar a Rosa: aparece **Análisis del día** («FC en reposo 8 % más alta que su promedio de 7 días»). | «Todos tus seres queridos en un solo lugar. Veiller compara cada día con lo habitual de ella y te avisa si algo se sale de lo normal.» | «Una app, todos tus pacientes» · «Análisis del día» |
| 4 | 0:23–0:33 | Toque en **Ubicación**: mapa con el marcador de Rosa, el círculo de la zona «Casa», «hace 8 min · ±20 m». Toque en **Cómo llegar**. | «¿Dónde está? Lo ves en el mapa, y si sale de su zona habitual, también te avisamos.» | «Ubicación · Zona habitual» |
| 5 | 0:33–0:43 | Detalle de la alerta: «ALERTA CRÍTICA · Rosa Martínez», notificados «Laura, Juan». Toque en **Llamar a Rosa**; luego **Marcar como atendida**. Cambio a **Juan**: «Atendida por Laura». | «Un toque para llamarla. Y todo el círculo ve quién la atendió.» | «Llama · Atiende · Todo el círculo lo sabe» |
| 6 | 0:43–0:49 | Pantalla **Mis permisos** de Rosa con los interruptores de consentimiento (incluida la ubicación). | «Y ella decide qué datos comparte: su privacidad, siempre primero.» | «Tú controlas tus datos» |
| 7 | 0:49–0:58 | Pantalla **Veiller Premium** (tabla Gratis/Premium) y cierre con logo y lema. | «Gratis para empezar; Premium para toda la familia. Veiller: cuidar sin llamar cada hora.» | «Gratis: 2 cuidadores · Premium: 8 + histórico» → **Veiller** |

### Texto completo de la voz en off (≈ 135 palabras)

> ¿Cómo está tu mamá ahora mismo? Llamar cada hora no es vida.
> Veiller lee los datos de su reloj y los envía de forma segura. Y si ella necesita ayuda, un botón avisa a su familia.
> Todos tus seres queridos en un solo lugar. Veiller compara cada día con lo habitual de ella y te avisa si algo se sale de lo normal.
> ¿Dónde está? Lo ves en el mapa, y si sale de su zona habitual, también te avisamos.
> Un toque para llamarla. Y todo el círculo ve quién la atendió.
> Y ella decide qué datos comparte: su privacidad, siempre primero.
> Gratis para empezar; Premium para toda la familia. Veiller: cuidar sin llamar cada hora.

## Preparación de la grabación

- **Servidor de desarrollo con datos de demostración** (`docs/dev/demo_data.md`), contraseña de todas las cuentas: `Veiller-Demo-2026`. Requiere que el último despliegue de `dev` haya terminado (migraciones nuevas).
- **Cuentas:** `rosa@veiller.test` (adulto mayor), `laura@veiller.test` y `juan@veiller.test` (cuidadores).
- **Datos de Rosa:** 128 lpm (alerta crítica abierta al sembrar), posición ≈150 m al norte de «Casa» (Plaza de Bolívar), tiempo de pantalla bajo hoy. Los datos se reconstruyen cada 15 minutos: grabar poco después de reiniciar la API, con la alerta sin atender (`docker compose restart api`).
- **Escena 2:** el botón «Avisar a mis cuidadores» abre una alerta *manual* aparte; para no mezclarla con la de 128 lpm, grabar esa toma al final y no usarla en la escena 5, o resolverla antes.
- **Permisos en el teléfono de Rosa:** ubicación concedida y notificaciones activadas.
- **Dos teléfonos** (o dos tomas): Laura en uno, Juan y Rosa en el otro.
- Modo «No molestar», batería 100 %, hora 9:41. Grabar con `adb shell screenrecord`; 1080×1920.
- El mapa necesita internet para cargar las teselas: probar antes de grabar.

## Qué **no** prometer en el video

- **Notificación push** en el teléfono del cuidador: el código está listo pero falta configurar Firebase (`google-services.json`). No mostrarla hasta probarla; si se completa, añadir un plano de la notificación entre las escenas 2 y 3 (+4 s, recortando la escena 6).
- **Pago Premium:** es **simulado** (no hay cobro real). Mostrar la pantalla de planes, no hablar de «pagar con tarjeta».
- **Batería y ECG:** el reloj no los expone en Health Connect; no enseñar esas tarjetas.
- No decir «detecta emergencias médicas»: Veiller **no es un dispositivo médico**; decir «avisa cuando algo se sale de lo normal».

## Variante de 30 s

Escenas 1 (3 s), 3 (8 s), 4 (9 s), 5 (6 s) y 7 (4 s). Voz: «¿Cómo está tu mamá? Veiller te avisa cuando algo se sale de lo normal, te muestra dónde está, y con un toque la llamas. Todo el círculo lo sabe. Veiller: cuidar sin llamar cada hora.»
