# Backend de Google Sheets (Apps Script)

`Code.gs` es el script de la hoja, con tres cambios respecto a la versión anterior:

1. **Contraseña fuera del código.** `ADMIN_PASSWORD` se lee solo de *Propiedades del script*. Si no está, nadie
   entra al panel. (La clave anterior estuvo escrita en el código y pegada en un chat: cámbiala.)
2. **Webhook de GitHub** (`action: "release"`): al publicar un release, la Action crea o actualiza la fila en
   *Releases* (edición `TODAS`, canal `STABLE`, o `BETA` si el release es pre-release).
3. **Aviso en el inicio:** la respuesta incluye `config.mensaje`; el launcher lo lee de ahí (antes solo iba en
   `mensaje`, que el launcher no usaba). El launcher además envía `vn` (versionName) para el registro.
4. **Códigos Kazevel Pro de un solo uso (`Codigos`):** el script crea automáticamente la pestaña `Codigos`
   (`codigo`, `estado`, `plan`, `device_id`, `cliente`, `creado_en`, `usado_en`, `expira_en`, `notas`) y agrega
   las columnas `plan`, `codigo_pro` y `pro_expira` en `Dispositivos`.
   - Endpoint público de canje atómico (`LockService`): `GET/POST ?action=redeem&code=KZV-XXXX-XXXX&id=XXXX-XXXX`.
     - Si el código está `DISPONIBLE` y no expiró: lo marca `USADO`, lo vincula al `device_id` y activa `plan = "PRO"` en `Dispositivos`.
     - Si el mismo `device_id` vuelve a canjear su propio código: reactivación idempotente (`already_bound: true`).
     - Si otro vehículo intenta usarlo: devuelve `error_code: "ALREADY_USED"`.
     - Siempre incluye `redeemed: true` en el JSON de éxito.
   - Acciones admin (requieren token de sesión): `generate_codes`, `revoke_code` (opcionalmente regresa el equipo a `FREE`), `delete_code`.

## Propiedades del script (Configuración del proyecto → Propiedades del script)
| Nombre | Valor |
|---|---|
| `ADMIN_PASSWORD` | contraseña del panel web |
| `WEBHOOK_TOKEN` | texto largo aleatorio; el mismo va en el secret `SHEETS_WEBHOOK_TOKEN` de GitHub |
| `DEFAULT_EDICION` | (opcional) por ejemplo `TODAS`, para que los equipos nuevos reciban actualizaciones sin asignarlos a mano |
| `RELEASE_EDICION` | (opcional) edición con la que se publican los releases; por defecto `TODAS` |

## Publicar los cambios
Pegar `Code.gs` en el editor de Apps Script → Implementar → Gestionar implementaciones → editar la implementación
existente → *Nueva versión* (la URL `/exec` se mantiene). O por línea de comandos con `clasp` (ver abajo).

> **Importante:** hasta publicar la *Nueva versión* en Apps Script, el launcher `v11.2+` detectará que el servidor aún
> no incluye `action=redeem` y mostrará un aviso claro en lugar de dar falsos positivos.

## Secrets en GitHub (repo KazevelOS → Settings → Secrets and variables → Actions)
- `SHEETS_WEBHOOK_URL`: la URL `/exec` de la implementación.
- `SHEETS_WEBHOOK_TOKEN`: el mismo valor que `WEBHOOK_TOKEN`.

## Panel web
Está en `docs/panel/` (GitHub Pages: Settings → Pages → rama `main`, carpeta `/docs`; queda en
`https://gregorydev08.github.io/KazevelOS/panel/`). Al iniciar sesión pide la URL `/exec` y la contraseña.
Incluye la pestaña **🔑 Códigos Pro** para generar, copiar (código o mensaje de WhatsApp), filtrar, revocar y eliminar códigos.

## Edición remota con clasp
```
npm install -g @google/clasp
clasp login            # abre el navegador; inicia sesión con la cuenta dueña de la hoja
clasp clone <ID_DEL_SCRIPT> --rootDir tools/sheets
clasp push             # sube Code.gs al proyecto
clasp deploy           # nueva versión de la implementación
```
El ID está en el editor de Apps Script → Configuración del proyecto. Hay que activar la *API de Apps Script* en
https://script.google.com/home/usersettings.
