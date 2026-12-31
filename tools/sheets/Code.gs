/**
 * Kazevel OS & Kazevel Air · Backend API & Panel de Control OTA (por GreSoft Automotive)
 * Compatible con:
 *   1) Kazevel OS en radios Android (GET/POST ?id=...&v=...&vn=...)
 *   2) Panel Web Administrativo en GitHub Pages (POST JSON con action + token)
 *   3) GitHub Actions: al publicar un release (v* o air-v*) llega action="release" y se crea/actualiza la fila en Releases.
 *
 * PROPIEDADES DEL SCRIPT (Configuración del proyecto -> Propiedades del script). No van escritas en el código:
 *   ADMIN_PASSWORD   contraseña del panel web (obligatoria: sin ella nadie puede entrar al panel)
 *   WEBHOOK_TOKEN    clave compartida con GitHub Actions (secret SHEETS_WEBHOOK_TOKEN)
 *   DEFAULT_EDICION  (opcional) edición que se asigna a los equipos nuevos; por defecto SIN_ASIGNAR
 *   RELEASE_EDICION  (opcional) edición con la que se publican los releases de GitHub; por defecto TODAS
 */

const TOKEN_TTL_SECONDS = 21600; // 6 horas de sesión
const TZ = "America/Guayaquil";
const MAX_LOGS = 1000;

function prop_(name, fallback) {
  const v = PropertiesService.getScriptProperties().getProperty(name);
  return v === null || v === "" ? fallback : v;
}

function doGet(e) {
  const params = e && e.parameter ? e.parameter : {};
  const action = String(params.action || "").trim();
  if (action === "redeem") {
    return handleRedeemCode_(params);
  }
  if (action === "track_ping" || action === "track_register" || action === "track_status" || action === "track_cmd") {
    return handleTrackingAction_(action, params);
  }
  if (action && action.startsWith("admin_")) {
    return handleAdminAction_(params);
  }
  return handleLauncherSync_(params);
}

function doPost(e) {
  let params = e && e.parameter ? Object.assign({}, e.parameter) : {};
  if (e && e.postData && e.postData.contents) {
    try {
      const body = JSON.parse(e.postData.contents);
      params = Object.assign(params, body);
    } catch (err) {
      // Continuar con parámetros URL si no es JSON
    }
  }
  const action = String(params.action || "").trim();
  if (action === "release") {
    return handleReleaseWebhook_(params);
  }
  if (action === "redeem") {
    return handleRedeemCode_(params);
  }
  if (action === "track_ping" || action === "track_register" || action === "track_status" || action === "track_cmd") {
    return handleTrackingAction_(action, params);
  }
  if (action && action !== "sync") {
    return handleAdminAction_(params);
  }
  return handleLauncherSync_(params);
}

// ============================================================================
// 0. WEBHOOK DE GITHUB: publicar un release lo registra solo en la hoja "Releases"
// ============================================================================
function handleReleaseWebhook_(p) {
  const expected = prop_("WEBHOOK_TOKEN", "");
  if (!expected || String(p.token || "") !== expected) {
    return jsonResponse_({ ok: false, error: "Token de webhook inválido." });
  }
  const vCode = parseInt(p.version_code || "0", 10) || 0;
  const vName = String(p.version_name || "").trim();
  const apk = String(p.apk_url || "").trim();
  if (vCode <= 0 || !vName || !apk) {
    return jsonResponse_({ ok: false, error: "Faltan version_code, version_name o apk_url." });
  }
  const edicion = String(p.edicion || prop_("RELEASE_EDICION", "TODAS")).trim().toUpperCase();
  const canal = (p.prerelease === true || String(p.prerelease) === "true") ? "BETA" : "STABLE";
  const notas = String(p.notas || "").replace(/\r/g, "").trim().substring(0, 500);
  const fecha = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd");
  const nowStr = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd HH:mm:ss");

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const sheets = getAllSheets_(ss);
    const map = getHeaderMap_(sheets.shRel);
    const totalCols = Math.max(sheets.shRel.getLastColumn(), Object.keys(map).length);
    const last = sheets.shRel.getLastRow();

    // Si ya existe esa versión para esa edición y canal, se actualiza en vez de duplicar.
    let target = -1;
    if (last >= 2) {
      const vals = sheets.shRel.getRange(2, 1, last - 1, totalCols).getValues();
      for (let i = 0; i < vals.length; i++) {
        if ((parseInt(vals[i][map["version_code"]] || "0", 10) || 0) === vCode &&
            String(vals[i][map["edicion"]] || "").trim().toUpperCase() === edicion &&
            String(vals[i][map["canal"]] || "").trim().toUpperCase() === canal) {
          target = i + 2;
          break;
        }
      }
    }
    const isNew = target === -1;
    if (isNew) target = findFirstEmptyRow_(sheets.shRel, map["version_code"] + 1);

    const row = new Array(totalCols).fill("");
    row[map["version_code"]] = vCode;
    row[map["version_name"]] = vName;
    row[map["edicion"]] = edicion;
    row[map["canal"]] = canal;
    row[map["estado"]] = "ACTIVA";
    row[map["apk_url"]] = apk;
    row[map["notas_version"]] = notas;
    row[map["fecha_publicacion"]] = fecha;
    sheets.shRel.getRange(target, 1, 1, totalCols).setValues([row]);
    sheets.shRel.getRange(target, map["version_name"] + 1).setNumberFormat("@").setValue(vName);

    appendLogRow_(sheets.shLog, nowStr, "GITHUB", "Sistema OTA", "v" + vName + " (" + vCode + ")",
        edicion + " [" + canal + " · ACTIVA]", isNew ? "[GITHUB] Release publicado" : "[GITHUB] Release actualizado");
  } finally {
    lock.releaseLock();
  }
  return jsonResponse_({ ok: true, version_code: vCode, version_name: vName, edicion: edicion, canal: canal });
}

// ============================================================================
// 1. ENDPOINT PARA RADIOS ANDROID (CarLauncher)
// ============================================================================
function handleLauncherSync_(params) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const sheets = getAllSheets_(ss);
  const shDev = sheets.shDev;
  const shRel = sheets.shRel;
  const shLog = sheets.shLog;

  const deviceId = String(params.id || params.device_id || params.deviceId || "").trim().toUpperCase();
  if (!deviceId) {
    return jsonResponse_({ ok: false, error: "Falta parametro id / device_id" });
  }

  const nowStr = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd HH:mm:ss");
  const todayStr = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd");
  const appCode = parseInt(params.v || params.version_code || params.versionCode || "0", 10) || 0;
  const appName = String(params.vn || params.version_name || params.versionName || "").trim();
  const reportedVer = appCode > 0
    ? (appName ? ("v" + appName + " (" + appCode + ")") : ("v" + appCode + ".0 (code " + appCode + ")"))
    : "Desconocida";

  const defaultEdicion = String(prop_("DEFAULT_EDICION", "SIN_ASIGNAR")).toUpperCase();
  const devMap = getHeaderMap_(shDev);
  const totalDevCols = Math.max(shDev.getLastColumn(), Object.keys(devMap).length);
  const devLastRow = shDev.getLastRow();
  let targetRow = -1;
  let devRecord = {
    cliente: "Nuevo Cliente",
    estado_licencia: "ACTIVO",
    plan: "FREE",
    codigo_pro: "",
    pro_expira: "",
    edicion: defaultEdicion,
    canal_ota: "STABLE",
    pack_url: "",
    pack_version: 0,
    mensaje: ""
  };

  if (devLastRow >= 2) {
    const devValues = shDev.getRange(2, 1, devLastRow - 1, totalDevCols).getValues();
    for (let i = 0; i < devValues.length; i++) {
      const rowId = String(devValues[i][devMap["device_id"]] || "").trim().toUpperCase();
      if (rowId === deviceId) {
        targetRow = i + 2;
        devRecord.cliente = String(devValues[i][devMap["cliente"]] || "Sin asignar").trim();
        devRecord.estado_licencia = String(devValues[i][devMap["estado_licencia"]] || "ACTIVO").trim().toUpperCase();
        if (devMap["plan"] !== undefined) {
          devRecord.plan = String(devValues[i][devMap["plan"]] || "").trim().toUpperCase();
        } else {
          devRecord.plan = "";
        }
        if (devMap["codigo_pro"] !== undefined) {
          devRecord.codigo_pro = String(devValues[i][devMap["codigo_pro"]] || "").trim().toUpperCase();
        }
        if (devMap["pro_expira"] !== undefined) {
          devRecord.pro_expira = formatDateOnly_(devValues[i][devMap["pro_expira"]]);
        }
        if (devMap["edicion"] !== undefined) {
          const ed = String(devValues[i][devMap["edicion"]] || "").trim().toUpperCase();
          devRecord.edicion = ed || "SIN_ASIGNAR";
        }
        devRecord.canal_ota = String(devValues[i][devMap["canal_ota"]] || "STABLE").trim().toUpperCase();
        devRecord.pack_url = String(devValues[i][devMap["pack_url"]] || "").trim();
        devRecord.pack_version = parseInt(devValues[i][devMap["pack_version"]] || "0", 10) || 0;
        if (devMap["mensaje"] !== undefined) {
          devRecord.mensaje = String(devValues[i][devMap["mensaje"]] || "").trim();
        }
        break;
      }
    }
  }

  // Resolver plan efectivo respetando revocación/suspensión y expiración.
  let effectivePlan = devRecord.plan;
  if (!effectivePlan) {
    if (devRecord.estado_licencia === "PRO" || devRecord.estado_licencia === "PREMIUM" || devRecord.estado_licencia === "VIP") {
      effectivePlan = "PRO";
    } else {
      effectivePlan = "FREE";
    }
  }
  let proExpirado = false;
  if (devRecord.estado_licencia === "SUSPENDIDO" || devRecord.estado_licencia === "REVOCADO" || devRecord.estado_licencia === "BLOQUEADO") {
    effectivePlan = "FREE";
  } else if (devRecord.pro_expira && /^\d{4}-\d{2}-\d{2}$/.test(devRecord.pro_expira) && todayStr > devRecord.pro_expira) {
    effectivePlan = "FREE";
    proExpirado = true;
  }

  let logDetail = "[" + devRecord.edicion + " · " + effectivePlan + "] Sincronización OK";
  if (targetRow === -1) {
    const insertRow = findFirstEmptyRow_(shDev, devMap["device_id"] + 1);
    const newRow = new Array(totalDevCols).fill("");
    newRow[devMap["device_id"]] = deviceId;
    newRow[devMap["cliente"]] = "Nuevo Cliente";
    newRow[devMap["estado_licencia"]] = "ACTIVO";
    if (devMap["plan"] !== undefined) newRow[devMap["plan"]] = "FREE";
    if (devMap["codigo_pro"] !== undefined) newRow[devMap["codigo_pro"]] = "";
    if (devMap["pro_expira"] !== undefined) newRow[devMap["pro_expira"]] = "";
    if (devMap["edicion"] !== undefined) newRow[devMap["edicion"]] = defaultEdicion;
    newRow[devMap["canal_ota"]] = "STABLE";
    newRow[devMap["pack_version"]] = 0;
    newRow[devMap["version_instalada"]] = reportedVer;
    newRow[devMap["ultima_conexion"]] = nowStr;
    shDev.getRange(insertRow, 1, 1, totalDevCols).setValues([newRow]);
    logDetail = defaultEdicion === "SIN_ASIGNAR" ? "Nuevo dispositivo - asignar edición" : "Nuevo dispositivo";
  } else {
    if (devMap["version_instalada"] !== undefined) {
      shDev.getRange(targetRow, devMap["version_instalada"] + 1).setValue(reportedVer);
    }
    if (devMap["ultima_conexion"] !== undefined) {
      shDev.getRange(targetRow, devMap["ultima_conexion"] + 1).setValue(nowStr);
    }
    if (proExpirado && devMap["plan"] !== undefined) {
      shDev.getRange(targetRow, devMap["plan"] + 1).setValue("FREE");
      logDetail = "[PRO] Plan expirado (" + devRecord.pro_expira + ")";
    }
  }

  const bestRelease = findLatestRelease_(shRel, devRecord.edicion, devRecord.canal_ota);
  const otaCode = bestRelease ? bestRelease.version_code : 0;
  const otaName = bestRelease ? bestRelease.version_name : "";
  const otaUrl = bestRelease ? bestRelease.apk_url : "";
  const otaNotes = bestRelease ? bestRelease.notas_version : "";

  const otaSummary = (devRecord.edicion === "SIN_ASIGNAR")
    ? "Sin edición asignada"
    : ((otaCode > appCode && otaUrl)
        ? ("Disponible v" + otaName + " (" + otaCode + ")")
        : (otaCode > 0 ? ("Al día (máx v" + otaName + ")") : "Sin releases para " + devRecord.edicion));

  appendLogRow_(shLog, nowStr, deviceId, devRecord.cliente, reportedVer, otaSummary, logDetail);

  return jsonResponse_({
    ok: true,
    device_id: deviceId,
    cliente: devRecord.cliente,
    estado: devRecord.estado_licencia,
    plan: effectivePlan,
    codigo_pro: effectivePlan === "FREE" ? "" : devRecord.codigo_pro,
    pro_expira: effectivePlan === "FREE" ? "" : devRecord.pro_expira,
    pro_expirado: proExpirado,
    edicion: devRecord.edicion,
    canal: devRecord.canal_ota,
    mensaje: devRecord.mensaje,
    // El launcher lee el aviso destacado de config.mensaje.
    config: { mensaje: devRecord.mensaje },
    pack: {
      url: devRecord.pack_url,
      version: devRecord.pack_version
    },
    ota: bestRelease ? {
      version_code: otaCode,
      version_name: otaName,
      apk_url: otaUrl,
      notas: otaNotes
    } : null
  });
}

// ============================================================================
// 1.5. CANJE ATÓMICO DE CÓDIGOS PRO DE UN SOLO USO
// ============================================================================
function handleRedeemCode_(params) {
  const deviceId = String(params.id || params.device_id || params.deviceId || "").trim().toUpperCase();
  const code = normalizeProCode_(params.code || params.codigo || "");
  const appCode = parseInt(params.v || params.version_code || params.versionCode || "0", 10) || 0;
  const appName = String(params.vn || params.version_name || params.versionName || "").trim();
  const reportedVer = appCode > 0
    ? (appName ? ("v" + appName + " (" + appCode + ")") : ("v" + appCode + ".0 (code " + appCode + ")"))
    : "Desconocida";

  if (!deviceId) {
    return jsonResponse_({ ok: false, error_code: "MISSING_DEVICE", error: "Falta el identificador del equipo." });
  }
  if (!/^KZV-[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(code)) {
    return jsonResponse_({ ok: false, error_code: "INVALID_FORMAT", error: "Formato inválido. Usa KZV-XXXX-XXXX." });
  }

  const now = new Date();
  const nowStr = Utilities.formatDate(now, TZ, "yyyy-MM-dd HH:mm:ss");
  const todayStr = Utilities.formatDate(now, TZ, "yyyy-MM-dd");
  const defaultEdicion = String(prop_("DEFAULT_EDICION", "SIN_ASIGNAR")).toUpperCase();

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const sheets = getAllSheets_(ss);
    const shCod = sheets.shCod;
    const shDev = sheets.shDev;
    const shLog = sheets.shLog;

    const codMap = getHeaderMap_(shCod);
    const totalCodCols = Math.max(shCod.getLastColumn(), Object.keys(codMap).length);
    const codLast = shCod.getLastRow();

    let codRowIdx = -1;
    let codRow = null;
    if (codLast >= 2) {
      const rows = shCod.getRange(2, 1, codLast - 1, totalCodCols).getValues();
      for (let i = 0; i < rows.length; i++) {
        if (normalizeProCode_(rows[i][codMap["codigo"]]) === code) {
          codRowIdx = i + 2;
          codRow = rows[i];
          break;
        }
      }
    }

    if (codRowIdx === -1) {
      appendLogRow_(shLog, nowStr, deviceId, "-", reportedVer, "Código " + code, "[PRO] Código no encontrado");
      return jsonResponse_({
        ok: false,
        error_code: "INVALID",
        error: "Código no encontrado. Verifica que esté bien escrito."
      });
    }

    const estado = String(codRow[codMap["estado"]] || "").trim().toUpperCase();
    const rowPlan = String(codRow[codMap["plan"]] || "PRO").trim().toUpperCase() || "PRO";
    const boundDevice = String(codRow[codMap["device_id"]] || "").trim().toUpperCase();
    const codCliente = String(codRow[codMap["cliente"]] || "").trim();
    const expiraEn = formatDateOnly_(codRow[codMap["expira_en"]]);

    if (estado === "REVOCADO") {
      appendLogRow_(shLog, nowStr, deviceId, codCliente || "-", reportedVer, "Código " + code, "[PRO] Intento con código revocado");
      return jsonResponse_({
        ok: false,
        error_code: "REVOKED",
        error: "Este código fue revocado por GreSoft Automotive."
      });
    }

    if (expiraEn && /^\d{4}-\d{2}-\d{2}$/.test(expiraEn) && todayStr > expiraEn) {
      appendLogRow_(shLog, nowStr, deviceId, codCliente || "-", reportedVer, "Código " + code, "[PRO] Intento con código expirado");
      return jsonResponse_({
        ok: false,
        error_code: "EXPIRED",
        error: "Este código expiró el " + expiraEn + "."
      });
    }

    if (estado === "USADO" && boundDevice && boundDevice !== deviceId) {
      appendLogRow_(shLog, nowStr, deviceId, codCliente || "-", reportedVer, "Vinculado a " + boundDevice, "[PRO] Intento código ya usado");
      return jsonResponse_({
        ok: false,
        error_code: "ALREADY_USED",
        error: "Este código ya fue usado en otro vehículo."
      });
    }

    const alreadyBound = (estado === "USADO" && boundDevice === deviceId);

    // Upsert en Dispositivos
    const devMap = getHeaderMap_(shDev);
    const totalDevCols = Math.max(shDev.getLastColumn(), Object.keys(devMap).length);
    const devLast = shDev.getLastRow();
    let devRowIdx = -1;
    let devRow = null;
    if (devLast >= 2) {
      const devVals = shDev.getRange(2, 1, devLast - 1, totalDevCols).getValues();
      for (let i = 0; i < devVals.length; i++) {
        if (String(devVals[i][devMap["device_id"]] || "").trim().toUpperCase() === deviceId) {
          devRowIdx = i + 2;
          devRow = devVals[i];
          break;
        }
      }
    }

    const existingCliente = devRow ? String(devRow[devMap["cliente"]] || "").trim() : "";
    const isGenericCliente = function(name) {
      const n = String(name || "").trim().toLowerCase();
      return !n || n === "nuevo cliente" || n === "sin asignar";
    };
    let finalCliente = existingCliente;
    if (isGenericCliente(finalCliente) && !isGenericCliente(codCliente)) {
      finalCliente = codCliente;
    } else if (isGenericCliente(finalCliente)) {
      finalCliente = "Cliente Pro";
    }

    if (devRowIdx === -1) {
      const insertRow = findFirstEmptyRow_(shDev, devMap["device_id"] + 1);
      const newDev = new Array(totalDevCols).fill("");
      newDev[devMap["device_id"]] = deviceId;
      newDev[devMap["cliente"]] = finalCliente;
      newDev[devMap["estado_licencia"]] = "ACTIVO";
      if (devMap["plan"] !== undefined) newDev[devMap["plan"]] = rowPlan;
      if (devMap["codigo_pro"] !== undefined) newDev[devMap["codigo_pro"]] = code;
      if (devMap["pro_expira"] !== undefined) newDev[devMap["pro_expira"]] = expiraEn;
      if (devMap["edicion"] !== undefined) newDev[devMap["edicion"]] = defaultEdicion;
      newDev[devMap["canal_ota"]] = "STABLE";
      newDev[devMap["pack_version"]] = 0;
      newDev[devMap["version_instalada"]] = reportedVer;
      newDev[devMap["ultima_conexion"]] = nowStr;
      shDev.getRange(insertRow, 1, 1, totalDevCols).setValues([newDev]);
      if (devMap["pro_expira"] !== undefined && expiraEn) {
        shDev.getRange(insertRow, devMap["pro_expira"] + 1).setNumberFormat("@").setValue(expiraEn);
      }
    } else {
      devRow[devMap["cliente"]] = finalCliente;
      devRow[devMap["estado_licencia"]] = "ACTIVO";
      if (devMap["plan"] !== undefined) devRow[devMap["plan"]] = rowPlan;
      if (devMap["codigo_pro"] !== undefined) devRow[devMap["codigo_pro"]] = code;
      if (devMap["pro_expira"] !== undefined) devRow[devMap["pro_expira"]] = expiraEn;
      if (devMap["version_instalada"] !== undefined && appCode > 0) {
        devRow[devMap["version_instalada"]] = reportedVer;
      }
      if (devMap["ultima_conexion"] !== undefined) devRow[devMap["ultima_conexion"]] = nowStr;
      shDev.getRange(devRowIdx, 1, 1, totalDevCols).setValues([devRow]);
      if (devMap["pro_expira"] !== undefined && expiraEn) {
        shDev.getRange(devRowIdx, devMap["pro_expira"] + 1).setNumberFormat("@").setValue(expiraEn);
      }
    }

    // Marcar código como USADO (o actualizar cliente si estaba vacío)
    if (!alreadyBound) {
      codRow[codMap["estado"]] = "USADO";
      codRow[codMap["device_id"]] = deviceId;
      codRow[codMap["usado_en"]] = nowStr;
    }
    if (isGenericCliente(codCliente) && !isGenericCliente(finalCliente)) {
      codRow[codMap["cliente"]] = finalCliente;
    }
    shCod.getRange(codRowIdx, 1, 1, totalCodCols).setValues([codRow]);
    if (codMap["expira_en"] !== undefined && expiraEn) {
      shCod.getRange(codRowIdx, codMap["expira_en"] + 1).setNumberFormat("@").setValue(expiraEn);
    }

    appendLogRow_(
      shLog, nowStr, deviceId, finalCliente, reportedVer,
      rowPlan + " · " + code,
      alreadyBound ? "[PRO] Reactivación confirmada" : "[PRO] Código " + code + " activado"
    );

    return jsonResponse_({
      ok: true,
      redeemed: true,
      already_bound: alreadyBound,
      plan: rowPlan,
      code: code,
      cliente: finalCliente,
      expira_en: expiraEn,
      message: alreadyBound
        ? "Licencia Kazevel Pro restaurada en este equipo."
        : "¡Kazevel Pro activado en este vehículo!"
    });
  } catch (err) {
    return jsonResponse_({ ok: false, error_code: "SERVER_ERROR", error: "Error en servidor: " + err.message });
  } finally {
    lock.releaseLock();
  }
}

// ============================================================================
// 2. ENDPOINTS ADMINISTRATIVOS (Panel Web GitHub Pages)
// ============================================================================
function handleAdminAction_(params) {
  const action = String(params.action || "").trim();

  if (action === "admin_login") {
    const pass = String(params.password || "");
    const configuredPass = prop_("ADMIN_PASSWORD", "");
    if (!configuredPass) {
      return jsonResponse_({ ok: false, error: "Falta configurar ADMIN_PASSWORD en las propiedades del script." });
    }
    if (!pass || pass !== configuredPass) {
      return jsonResponse_({ ok: false, error: "Contraseña de administrador incorrecta." });
    }
    const token = Utilities.getUuid() + "-" + Date.now();
    CacheService.getScriptCache().put("ADM_" + token, "1", TOKEN_TTL_SECONDS);
    return jsonResponse_({
      ok: true,
      token: token,
      expires_in: TOKEN_TTL_SECONDS
    });
  }

  const token = String(params.token || "").trim();
  if (!token || !CacheService.getScriptCache().get("ADM_" + token)) {
    return jsonResponse_({
      ok: false,
      auth_error: true,
      error: "Sesión expirada o no autorizada. Inicia sesión nuevamente."
    });
  }
  CacheService.getScriptCache().put("ADM_" + token, "1", TOKEN_TTL_SECONDS);

  if (action === "admin_logout") {
    CacheService.getScriptCache().remove("ADM_" + token);
    return jsonResponse_({ ok: true });
  }

  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const sheets = getAllSheets_(ss);
  const nowStr = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd HH:mm:ss");

  try {
    if (action === "admin_dashboard") {
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "save_device") {
      const d = params.device || {};
      const originalId = String(params.original_id || d.device_id || "").trim().toUpperCase();
      const newId = String(d.device_id || "").trim().toUpperCase();
      if (!newId) return jsonResponse_({ ok: false, error: "El device_id es obligatorio." });

      const map = getHeaderMap_(sheets.shDev);
      const totalCols = Math.max(sheets.shDev.getLastColumn(), Object.keys(map).length);
      const lastRow = sheets.shDev.getLastRow();
      let targetRow = -1;

      if (lastRow >= 2) {
        const vals = sheets.shDev.getRange(2, 1, lastRow - 1, totalCols).getValues();
        for (let i = 0; i < vals.length; i++) {
          const rid = String(vals[i][map["device_id"]] || "").trim().toUpperCase();
          if (rid === originalId || rid === newId) {
            targetRow = i + 2;
            break;
          }
        }
      }

      const isNew = (targetRow === -1);
      if (isNew) {
        targetRow = findFirstEmptyRow_(sheets.shDev, map["device_id"] + 1);
      }

      const currentRow = isNew
        ? new Array(totalCols).fill("")
        : sheets.shDev.getRange(targetRow, 1, 1, totalCols).getValues()[0];

      currentRow[map["device_id"]] = newId;
      currentRow[map["cliente"]] = String(d.cliente || "Sin asignar").trim();
      currentRow[map["vehiculo"]] = String(d.vehiculo || "").trim();
      currentRow[map["telefono"]] = String(d.telefono || "").trim();
      currentRow[map["estado_licencia"]] = String(d.estado_licencia || "ACTIVO").trim().toUpperCase();
      if (map["plan"] !== undefined) {
        currentRow[map["plan"]] = String(d.plan || currentRow[map["plan"]] || "FREE").trim().toUpperCase() || "FREE";
      }
      if (map["codigo_pro"] !== undefined && d.codigo_pro !== undefined) {
        currentRow[map["codigo_pro"]] = String(d.codigo_pro || "").trim().toUpperCase();
      }
      if (map["pro_expira"] !== undefined && d.pro_expira !== undefined) {
        currentRow[map["pro_expira"]] = formatDateOnly_(d.pro_expira);
      }
      currentRow[map["edicion"]] = String(d.edicion || "SIN_ASIGNAR").trim().toUpperCase();
      currentRow[map["canal_ota"]] = String(d.canal_ota || "STABLE").trim().toUpperCase();
      currentRow[map["pack_url"]] = String(d.pack_url || "").trim();
      currentRow[map["pack_version"]] = parseInt(d.pack_version || "0", 10) || 0;
      if (map["mensaje"] !== undefined) {
        currentRow[map["mensaje"]] = String(d.mensaje || "").trim();
      }
      if (isNew) {
        currentRow[map["version_instalada"]] = String(d.version_instalada || "Pendiente").trim();
        currentRow[map["ultima_conexion"]] = nowStr;
      }

      sheets.shDev.getRange(targetRow, 1, 1, totalCols).setValues([currentRow]);
      appendLogRow_(
        sheets.shLog, nowStr, newId, currentRow[map["cliente"]],
        String(currentRow[map["version_instalada"]] || "-"),
        "Edición: " + currentRow[map["edicion"]],
        isNew ? "[WEB] Dispositivo creado" : "[WEB] Dispositivo actualizado"
      );
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "delete_device") {
      const targetId = String(params.device_id || "").trim().toUpperCase();
      const map = getHeaderMap_(sheets.shDev);
      const lastRow = sheets.shDev.getLastRow();
      if (lastRow >= 2 && targetId) {
        const vals = sheets.shDev.getRange(2, 1, lastRow - 1, sheets.shDev.getLastColumn()).getValues();
        for (let i = vals.length - 1; i >= 0; i--) {
          if (String(vals[i][map["device_id"]] || "").trim().toUpperCase() === targetId) {
            sheets.shDev.deleteRow(i + 2);
            appendLogRow_(sheets.shLog, nowStr, targetId, "-", "-", "-", "[WEB] Dispositivo eliminado");
            break;
          }
        }
      }
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "save_release") {
      const r = params.release || {};
      const rowIndex = parseInt(params.row_index || "0", 10) || 0;
      const vCode = parseInt(r.version_code || "0", 10) || 0;
      const vName = String(r.version_name || "").trim();
      const edicion = String(r.edicion || "").trim().toUpperCase();
      const canal = String(r.canal || "STABLE").trim().toUpperCase();
      const estado = String(r.estado || "ACTIVA").trim().toUpperCase();
      const apkUrl = String(r.apk_url || "").trim();
      const notas = String(r.notas_version || "").trim();
      const fecha = String(r.fecha_publicacion || Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd")).trim();

      if (vCode <= 0 || !vName || !edicion || !apkUrl) {
        return jsonResponse_({ ok: false, error: "Completa version_code, version_name, edición y apk_url." });
      }

      const map = getHeaderMap_(sheets.shRel);
      const totalCols = Math.max(sheets.shRel.getLastColumn(), Object.keys(map).length);
      const isNew = (rowIndex < 2);
      const targetRow = isNew ? findFirstEmptyRow_(sheets.shRel, map["version_code"] + 1) : rowIndex;

      const rowArr = new Array(totalCols).fill("");
      rowArr[map["version_code"]] = vCode;
      rowArr[map["version_name"]] = vName;
      rowArr[map["edicion"]] = edicion;
      rowArr[map["canal"]] = canal;
      rowArr[map["estado"]] = estado;
      rowArr[map["apk_url"]] = apkUrl;
      rowArr[map["notas_version"]] = notas;
      rowArr[map["fecha_publicacion"]] = fecha;

      sheets.shRel.getRange(targetRow, 1, 1, totalCols).setValues([rowArr]);
      sheets.shRel.getRange(targetRow, map["version_name"] + 1).setNumberFormat("@").setValue(vName);

      appendLogRow_(
        sheets.shLog, nowStr, "ADMIN", "Sistema OTA",
        "v" + vName + " (" + vCode + ")",
        edicion + " [" + canal + " · " + estado + "]",
        isNew ? "[WEB] Nueva release publicada" : "[WEB] Release actualizada"
      );
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "delete_release") {
      const rowIndex = parseInt(params.row_index || "0", 10) || 0;
      if (rowIndex >= 2 && rowIndex <= sheets.shRel.getLastRow()) {
        sheets.shRel.deleteRow(rowIndex);
        appendLogRow_(sheets.shLog, nowStr, "ADMIN", "Sistema OTA", "-", "-", "[WEB] Release eliminada (fila " + rowIndex + ")");
      }
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "assign_ota") {
      const deviceIds = Array.isArray(params.device_ids) ? params.device_ids : [];
      const edicion = String(params.edicion || "").trim().toUpperCase();
      const canal = String(params.canal || "").trim().toUpperCase();
      const mensaje = String(params.mensaje || "").trim();
      const clearMensaje = Boolean(params.clear_mensaje);

      if (deviceIds.length === 0) {
        return jsonResponse_({ ok: false, error: "Selecciona al menos un dispositivo." });
      }

      const targetSet = {};
      deviceIds.forEach(id => { targetSet[String(id).trim().toUpperCase()] = true; });

      const map = getHeaderMap_(sheets.shDev);
      const totalCols = Math.max(sheets.shDev.getLastColumn(), Object.keys(map).length);
      const lastRow = sheets.shDev.getLastRow();

      if (lastRow >= 2) {
        const vals = sheets.shDev.getRange(2, 1, lastRow - 1, totalCols).getValues();
        for (let i = 0; i < vals.length; i++) {
          const rid = String(vals[i][map["device_id"]] || "").trim().toUpperCase();
          if (targetSet[rid]) {
            if (edicion && map["edicion"] !== undefined) vals[i][map["edicion"]] = edicion;
            if (canal && map["canal_ota"] !== undefined) vals[i][map["canal_ota"]] = canal;
            if (map["mensaje"] !== undefined) {
              if (clearMensaje) vals[i][map["mensaje"]] = "";
              else if (mensaje) vals[i][map["mensaje"]] = mensaje;
            }
            appendLogRow_(
              sheets.shLog, nowStr, rid, String(vals[i][map["cliente"]] || "-"),
              String(vals[i][map["version_instalada"]] || "-"),
              edicion ? ("Asignada: " + edicion) : "Mensaje actualizado",
              "[WEB] Despliegue dirigido aplicado"
            );
          }
        }
        sheets.shDev.getRange(2, 1, lastRow - 1, totalCols).setValues(vals);
      }
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "clear_logs") {
      const lastRow = sheets.shLog.getLastRow();
      if (lastRow >= 2) {
        sheets.shLog.deleteRows(2, lastRow - 1);
      }
      appendLogRow_(sheets.shLog, nowStr, "ADMIN", "Sistema", "-", "-", "[WEB] Historial de logs reiniciado");
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "generate_codes") {
      const count = Math.max(1, Math.min(50, parseInt(params.cantidad || "1", 10) || 1));
      const plan = String(params.plan || "PRO").trim().toUpperCase() || "PRO";
      const cliente = String(params.cliente || "").trim();
      const dias = Math.max(0, parseInt(params.dias_vigencia || "0", 10) || 0);
      const notas = String(params.notas || "").trim();
      let expiraEn = "";
      if (dias > 0) {
        const expDate = new Date(Date.now() + dias * 86400000);
        expiraEn = Utilities.formatDate(expDate, TZ, "yyyy-MM-dd");
      }

      const lock = LockService.getScriptLock();
      lock.waitLock(20000);
      const generated = [];
      try {
        const shCod = sheets.shCod;
        const map = getHeaderMap_(shCod);
        const totalCols = Math.max(shCod.getLastColumn(), Object.keys(map).length);
        const existingSet = {};
        const lastRow = shCod.getLastRow();
        if (lastRow >= 2) {
          const existingVals = shCod.getRange(2, map["codigo"] + 1, lastRow - 1, 1).getValues();
          for (let i = 0; i < existingVals.length; i++) {
            const c = normalizeProCode_(existingVals[i][0]);
            if (c) existingSet[c] = true;
          }
        }

        const newRows = [];
        for (let k = 0; k < count; k++) {
          const code = generateUniqueProCode_(existingSet, k);
          existingSet[code] = true;
          const row = new Array(totalCols).fill("");
          row[map["codigo"]] = code;
          row[map["estado"]] = "DISPONIBLE";
          row[map["plan"]] = plan;
          row[map["device_id"]] = "";
          row[map["cliente"]] = cliente;
          row[map["creado_en"]] = nowStr;
          row[map["usado_en"]] = "";
          row[map["expira_en"]] = expiraEn;
          row[map["notas"]] = notas;
          newRows.push(row);
          generated.push({
            codigo: code,
            estado: "DISPONIBLE",
            plan: plan,
            cliente: cliente,
            creado_en: nowStr,
            expira_en: expiraEn,
            notas: notas
          });
        }

        const startRow = findFirstEmptyRow_(shCod, map["codigo"] + 1);
        shCod.getRange(startRow, 1, newRows.length, totalCols).setValues(newRows);
        if (expiraEn && map["expira_en"] !== undefined) {
          shCod.getRange(startRow, map["expira_en"] + 1, newRows.length, 1).setNumberFormat("@");
        }
        appendLogRow_(
          sheets.shLog, nowStr, "ADMIN", cliente || "Codigos Pro", "-",
          count + " código(s) " + plan,
          "[WEB] Códigos generados: " + generated.map(g => g.codigo).join(", ").slice(0, 120)
        );
      } finally {
        lock.releaseLock();
      }
      return jsonResponse_(Object.assign(buildFullState_(sheets), { generated: generated }));
    }

    if (action === "revoke_code") {
      const code = normalizeProCode_(params.codigo || params.code || "");
      const downgradeDevice = params.downgrade_device !== false && String(params.downgrade_device) !== "false";
      if (!code) return jsonResponse_({ ok: false, error: "Código inválido." });

      const lock = LockService.getScriptLock();
      lock.waitLock(20000);
      try {
        const shCod = sheets.shCod;
        const map = getHeaderMap_(shCod);
        const totalCols = Math.max(shCod.getLastColumn(), Object.keys(map).length);
        const lastRow = shCod.getLastRow();
        let boundDevice = "";
        let found = false;

        if (lastRow >= 2) {
          const vals = shCod.getRange(2, 1, lastRow - 1, totalCols).getValues();
          for (let i = 0; i < vals.length; i++) {
            if (normalizeProCode_(vals[i][map["codigo"]]) === code) {
              boundDevice = String(vals[i][map["device_id"]] || "").trim().toUpperCase();
              shCod.getRange(i + 2, map["estado"] + 1).setValue("REVOCADO");
              found = true;
              break;
            }
          }
        }
        if (!found) return jsonResponse_({ ok: false, error: "Código no encontrado." });

        if (boundDevice && downgradeDevice) {
          downgradeDeviceById_(sheets.shDev, boundDevice, code);
        }
        appendLogRow_(
          sheets.shLog, nowStr, boundDevice || "ADMIN", "-", "-",
          "REVOCADO · " + code,
          "[WEB] Código Pro revocado" + (boundDevice && downgradeDevice ? " (equipo regresado a FREE)" : "")
        );
      } finally {
        lock.releaseLock();
      }
      return jsonResponse_(buildFullState_(sheets));
    }

    if (action === "delete_code") {
      const code = normalizeProCode_(params.codigo || params.code || "");
      if (!code) return jsonResponse_({ ok: false, error: "Código inválido." });

      const lock = LockService.getScriptLock();
      lock.waitLock(20000);
      try {
        const shCod = sheets.shCod;
        const map = getHeaderMap_(shCod);
        const lastRow = shCod.getLastRow();
        let boundDevice = "";
        let estado = "";
        let deleted = false;

        if (lastRow >= 2) {
          const vals = shCod.getRange(2, 1, lastRow - 1, shCod.getLastColumn()).getValues();
          for (let i = vals.length - 1; i >= 0; i--) {
            if (normalizeProCode_(vals[i][map["codigo"]]) === code) {
              estado = String(vals[i][map["estado"]] || "").trim().toUpperCase();
              boundDevice = String(vals[i][map["device_id"]] || "").trim().toUpperCase();
              shCod.deleteRow(i + 2);
              deleted = true;
              break;
            }
          }
        }
        if (!deleted) return jsonResponse_({ ok: false, error: "Código no encontrado." });

        if (estado === "USADO" && boundDevice) {
          downgradeDeviceById_(sheets.shDev, boundDevice, code);
        }
        appendLogRow_(
          sheets.shLog, nowStr, boundDevice || "ADMIN", "-", "-",
          "ELIMINADO · " + code,
          "[WEB] Código Pro eliminado" + (estado === "USADO" && boundDevice ? " (equipo regresado a FREE)" : "")
        );
      } finally {
        lock.releaseLock();
      }
      return jsonResponse_(buildFullState_(sheets));
    }

    return jsonResponse_({ ok: false, error: "Acción no reconocida: " + action });
  } catch (err) {
    return jsonResponse_({ ok: false, error: "Error en servidor: " + err.message });
  }
}

// ============================================================================
// 3. LECTURA COMPLETA DEL ESTADO PARA EL PANEL WEB
// ============================================================================
function buildFullState_(sheets) {
  const devMap = getHeaderMap_(sheets.shDev);
  const devLast = sheets.shDev.getLastRow();
  const dispositivos = [];
  if (devLast >= 2) {
    const rows = sheets.shDev.getRange(2, 1, devLast - 1, sheets.shDev.getLastColumn()).getValues();
    for (let i = 0; i < rows.length; i++) {
      const id = String(rows[i][devMap["device_id"]] || "").trim();
      if (!id) continue;
      const rawConn = rows[i][devMap["ultima_conexion"]];
      const connStr = (rawConn instanceof Date)
        ? Utilities.formatDate(rawConn, TZ, "yyyy-MM-dd HH:mm:ss")
        : String(rawConn || "").trim();
      dispositivos.push({
        row_index: i + 2,
        device_id: id,
        cliente: String(rows[i][devMap["cliente"]] || "").trim(),
        vehiculo: String(rows[i][devMap["vehiculo"]] || "").trim(),
        telefono: String(rows[i][devMap["telefono"]] || "").trim(),
        estado_licencia: String(rows[i][devMap["estado_licencia"]] || "ACTIVO").trim().toUpperCase(),
        plan: devMap["plan"] !== undefined
          ? (String(rows[i][devMap["plan"]] || "FREE").trim().toUpperCase() || "FREE")
          : "FREE",
        codigo_pro: devMap["codigo_pro"] !== undefined ? String(rows[i][devMap["codigo_pro"]] || "").trim().toUpperCase() : "",
        pro_expira: devMap["pro_expira"] !== undefined ? formatDateOnly_(rows[i][devMap["pro_expira"]]) : "",
        edicion: String(rows[i][devMap["edicion"]] || "SIN_ASIGNAR").trim().toUpperCase(),
        canal_ota: String(rows[i][devMap["canal_ota"]] || "STABLE").trim().toUpperCase(),
        pack_url: String(rows[i][devMap["pack_url"]] || "").trim(),
        pack_version: parseInt(rows[i][devMap["pack_version"]] || "0", 10) || 0,
        version_instalada: String(rows[i][devMap["version_instalada"]] || "").trim(),
        ultima_conexion: connStr,
        mensaje: devMap["mensaje"] !== undefined ? String(rows[i][devMap["mensaje"]] || "").trim() : ""
      });
    }
  }

  const relMap = getHeaderMap_(sheets.shRel);
  const relLast = sheets.shRel.getLastRow();
  const releases = [];
  if (relLast >= 2) {
    const rows = sheets.shRel.getRange(2, 1, relLast - 1, sheets.shRel.getLastColumn()).getValues();
    for (let i = 0; i < rows.length; i++) {
      const vCode = parseInt(rows[i][relMap["version_code"]] || "0", 10) || 0;
      const apkUrl = String(rows[i][relMap["apk_url"]] || "").trim();
      if (vCode <= 0 && !apkUrl) continue;
      const rawDate = rows[i][relMap["fecha_publicacion"]];
      const dateStr = (rawDate instanceof Date)
        ? Utilities.formatDate(rawDate, TZ, "yyyy-MM-dd")
        : String(rawDate || "").trim();
      releases.push({
        row_index: i + 2,
        version_code: vCode,
        version_name: String(rows[i][relMap["version_name"]] || vCode).trim().replace(",", "."),
        edicion: String(rows[i][relMap["edicion"]] || "").trim().toUpperCase(),
        canal: String(rows[i][relMap["canal"]] || "STABLE").trim().toUpperCase(),
        estado: String(rows[i][relMap["estado"]] || "ACTIVA").trim().toUpperCase(),
        apk_url: apkUrl,
        notas_version: String(rows[i][relMap["notas_version"]] || "").trim(),
        fecha_publicacion: dateStr
      });
    }
  }

  const logMap = getHeaderMap_(sheets.shLog);
  const logLast = sheets.shLog.getLastRow();
  const logs = [];
  if (logLast >= 2) {
    const rows = sheets.shLog.getRange(2, 1, logLast - 1, sheets.shLog.getLastColumn()).getValues();
    for (let i = rows.length - 1; i >= 0; i--) {
      const rawTs = rows[i][logMap["fecha_hora"]];
      if (!rawTs && !rows[i][logMap["device_id"]]) continue;
      const tsStr = (rawTs instanceof Date)
        ? Utilities.formatDate(rawTs, TZ, "yyyy-MM-dd HH:mm:ss")
        : String(rawTs || "").trim();
      logs.push({
        fecha_hora: tsStr,
        device_id: String(rows[i][logMap["device_id"]] || "").trim(),
        cliente: String(rows[i][logMap["cliente"]] || "").trim(),
        version_reportada: String(rows[i][logMap["version_reportada"]] || "").trim(),
        ota_ofrecida: String(rows[i][logMap["ota_ofrecida"]] || "").trim(),
        detalle: String(rows[i][logMap["detalle"]] || "").trim()
      });
      if (logs.length >= 250) break;
    }
  }

  const codMap = getHeaderMap_(sheets.shCod);
  const codLast = sheets.shCod.getLastRow();
  const codigos = [];
  if (codLast >= 2) {
    const rows = sheets.shCod.getRange(2, 1, codLast - 1, sheets.shCod.getLastColumn()).getValues();
    for (let i = rows.length - 1; i >= 0; i--) {
      const codigo = normalizeProCode_(rows[i][codMap["codigo"]]);
      if (!codigo) continue;
      codigos.push({
        row_index: i + 2,
        codigo: codigo,
        estado: String(rows[i][codMap["estado"]] || "DISPONIBLE").trim().toUpperCase(),
        plan: String(rows[i][codMap["plan"]] || "PRO").trim().toUpperCase(),
        device_id: String(rows[i][codMap["device_id"]] || "").trim().toUpperCase(),
        cliente: String(rows[i][codMap["cliente"]] || "").trim(),
        creado_en: formatDateTime_(rows[i][codMap["creado_en"]]),
        usado_en: formatDateTime_(rows[i][codMap["usado_en"]]),
        expira_en: formatDateOnly_(rows[i][codMap["expira_en"]]),
        notas: String(rows[i][codMap["notas"]] || "").trim()
      });
    }
  }

  return {
    ok: true,
    server_time: Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd HH:mm:ss"),
    dispositivos: dispositivos,
    releases: releases,
    codigos: codigos,
    logs: logs
  };
}

// ============================================================================
// 4. UTILIDADES INTERNAS DE SHEETS
// ============================================================================
function getAllSheets_(ss) {
  const shDev = ensureSheet_(ss, "Dispositivos", [
    "device_id", "cliente", "vehiculo", "telefono",
    "estado_licencia", "edicion", "canal_ota", "pack_url", "pack_version",
    "version_instalada", "ultima_conexion", "mensaje", "plan", "codigo_pro", "pro_expira"
  ]);
  ensureColumn_(shDev, "mensaje");
  ensureColumn_(shDev, "plan");
  ensureColumn_(shDev, "codigo_pro");
  ensureColumn_(shDev, "pro_expira");

  const shRel = ensureSheet_(ss, "Releases", [
    "version_code", "version_name", "edicion", "canal", "estado",
    "apk_url", "notas_version", "fecha_publicacion"
  ]);
  const shCod = ensureSheet_(ss, "Codigos", [
    "codigo", "estado", "plan", "device_id", "cliente",
    "creado_en", "usado_en", "expira_en", "notas"
  ]);
  const shLog = ensureSheet_(ss, "Logs", [
    "fecha_hora", "device_id", "cliente",
    "version_reportada", "ota_ofrecida", "detalle"
  ]);
  return { shDev: shDev, shRel: shRel, shCod: shCod, shLog: shLog };
}

function normalizeProCode_(raw) {
  const cleaned = String(raw || "").trim().toUpperCase().replace(/\s+/g, "");
  if (/^KZV[A-Z0-9]{8}$/.test(cleaned)) {
    return "KZV-" + cleaned.substring(3, 7) + "-" + cleaned.substring(7, 11);
  }
  return cleaned;
}

function generateUniqueProCode_(existingSet, saltIdx) {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  for (let attempt = 0; attempt < 25; attempt++) {
    const seed = Utilities.getUuid() + ":" + Date.now() + ":" + saltIdx + ":" + attempt + ":" + Math.random();
    const digest = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, seed);
    let chars = "";
    for (let i = 0; i < 8; i++) {
      const b = digest[i] < 0 ? digest[i] + 256 : digest[i];
      chars += alphabet.charAt(b % alphabet.length);
    }
    const code = "KZV-" + chars.substring(0, 4) + "-" + chars.substring(4, 8);
    if (!existingSet[code]) return code;
  }
  throw new Error("No se pudo generar un código único.");
}

function downgradeDeviceById_(shDev, deviceId, expectedCode) {
  const map = getHeaderMap_(shDev);
  const lastRow = shDev.getLastRow();
  if (lastRow < 2) return;
  const totalCols = Math.max(shDev.getLastColumn(), Object.keys(map).length);
  const vals = shDev.getRange(2, 1, lastRow - 1, totalCols).getValues();
  for (let i = 0; i < vals.length; i++) {
    const rid = String(vals[i][map["device_id"]] || "").trim().toUpperCase();
    if (rid !== deviceId) continue;
    const devCode = map["codigo_pro"] !== undefined ? normalizeProCode_(vals[i][map["codigo_pro"]]) : "";
    if (!expectedCode || !devCode || devCode === expectedCode) {
      if (map["plan"] !== undefined) shDev.getRange(i + 2, map["plan"] + 1).setValue("FREE");
      if (map["codigo_pro"] !== undefined) shDev.getRange(i + 2, map["codigo_pro"] + 1).setValue("");
      if (map["pro_expira"] !== undefined) shDev.getRange(i + 2, map["pro_expira"] + 1).setValue("");
    }
    break;
  }
}

function handleTrackingAction_(action, p) {
  const deviceId = String(p.id || p.device_id || "").trim().toUpperCase();
  if (!deviceId) return jsonResponse_({ ok: false, error: "Falta device_id." });
  const nowStr = Utilities.formatDate(new Date(), TZ, "yyyy-MM-dd HH:mm:ss");

  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const sh = ensureSheet_(ss, "Rastreo", [
      "device_id", "pin_hash", "estado_robo", "lat", "lon",
      "velocidad", "encendido", "mensaje_alerta", "comando_pendiente", "ultimo_ping",
      "ultimo_evento", "evento_ts"
    ]);
    ensureColumn_(sh, "ultimo_evento");
    ensureColumn_(sh, "evento_ts");
    const map = getHeaderMap_(sh);
    const totalCols = Math.max(sh.getLastColumn(), Object.keys(map).length);
    const last = sh.getLastRow();
    let rowIdx = -1;
    let row = null;
    if (last >= 2) {
      const vals = sh.getRange(2, 1, last - 1, totalCols).getValues();
      for (let i = 0; i < vals.length; i++) {
        if (String(vals[i][map["device_id"]] || "").trim().toUpperCase() === deviceId) {
          rowIdx = i + 2;
          row = vals[i];
          break;
        }
      }
    }

    if (action === "track_register") {
      const pinHash = String(p.pin_hash || "").trim().toLowerCase();
      if (!pinHash) return jsonResponse_({ ok: false, error: "Falta pin_hash." });
      if (rowIdx === -1) {
        rowIdx = findFirstEmptyRow_(sh, map["device_id"] + 1);
        row = new Array(totalCols).fill("");
        row[map["device_id"]] = deviceId;
        row[map["estado_robo"]] = "NORMAL";
      }
      row[map["pin_hash"]] = pinHash;
      row[map["ultimo_ping"]] = nowStr;
      sh.getRange(rowIdx, 1, 1, totalCols).setValues([row]);
      return jsonResponse_({ ok: true, registered: true, device_id: deviceId });
    }

    if (action === "track_ping") {
      if (rowIdx === -1) {
        rowIdx = findFirstEmptyRow_(sh, map["device_id"] + 1);
        row = new Array(totalCols).fill("");
        row[map["device_id"]] = deviceId;
        row[map["estado_robo"]] = "NORMAL";
      }
      if (p.lat !== undefined && p.lat !== "") row[map["lat"]] = p.lat;
      if (p.lon !== undefined && p.lon !== "") row[map["lon"]] = p.lon;
      if (p.spd !== undefined && p.spd !== "") row[map["velocidad"]] = p.spd;
      row[map["encendido"]] = String(p.ign || "1");
      if (p.event !== undefined && String(p.event).trim() !== "") {
        row[map["ultimo_evento"]] = String(p.event).trim();
        row[map["evento_ts"]] = nowStr;
      }
      const cmd = String(row[map["comando_pendiente"]] || "").trim().toUpperCase();
      const estadoRobo = String(row[map["estado_robo"]] || "NORMAL").trim().toUpperCase();
      const msg = String(row[map["mensaje_alerta"]] || "").trim();
      row[map["comando_pendiente"]] = "";
      row[map["ultimo_ping"]] = nowStr;
      sh.getRange(rowIdx, 1, 1, totalCols).setValues([row]);
      return jsonResponse_({ ok: true, estado_robo: estadoRobo, mensaje_alerta: msg, comando: cmd });
    }

    // Acciones autenticadas con PIN de dueño
    const pinHash = String(p.pin_hash || "").trim().toLowerCase();
    if (rowIdx === -1) return jsonResponse_({ ok: false, error: "Equipo no registrado en Rastreo." });
    const storedHash = String(row[map["pin_hash"]] || "").trim().toLowerCase();
    if (!storedHash || pinHash !== storedHash) {
      return jsonResponse_({ ok: false, error: "PIN de dueño incorrecto." });
    }

    if (action === "track_cmd") {
      const cmd = String(p.cmd || "").trim().toUpperCase();
      const msg = String(p.mensaje || "").trim();
      if (cmd === "LOCK") {
        row[map["estado_robo"]] = "LOCKED";
        row[map["mensaje_alerta"]] = msg;
      } else if (cmd === "UNLOCK") {
        row[map["estado_robo"]] = "NORMAL";
        row[map["mensaje_alerta"]] = "";
      } else if (cmd === "ALERT") {
        row[map["mensaje_alerta"]] = msg;
        row[map["comando_pendiente"]] = "ALERT";
      } else if (cmd === "SIREN") {
        row[map["comando_pendiente"]] = "SIREN";
      } else {
        return jsonResponse_({ ok: false, error: "Comando no válido." });
      }
      sh.getRange(rowIdx, 1, 1, totalCols).setValues([row]);
    }

    return jsonResponse_({
      ok: true,
      device_id: deviceId,
      estado_robo: String(row[map["estado_robo"]] || "NORMAL").trim().toUpperCase(),
      lat: row[map["lat"]],
      lon: row[map["lon"]],
      velocidad: row[map["velocidad"]],
      encendido: row[map["encendido"]],
      mensaje_alerta: String(row[map["mensaje_alerta"]] || "").trim(),
      ultimo_ping: formatDateTime_(row[map["ultimo_ping"]]),
      ultimo_evento: map["ultimo_evento"] !== undefined ? String(row[map["ultimo_evento"]] || "").trim() : "",
      evento_ts: map["evento_ts"] !== undefined ? formatDateTime_(row[map["evento_ts"]]) : ""
    });
  } catch (err) {
    return jsonResponse_({ ok: false, error: "Error Rastreo: " + err.message });
  } finally {
    lock.releaseLock();
  }
}

function formatDateOnly_(val) {
  if (!val) return "";
  if (val instanceof Date) return Utilities.formatDate(val, TZ, "yyyy-MM-dd");
  return String(val).trim();
}

function formatDateTime_(val) {
  if (!val) return "";
  if (val instanceof Date) return Utilities.formatDate(val, TZ, "yyyy-MM-dd HH:mm:ss");
  return String(val).trim();
}

function findLatestRelease_(shRel, deviceEdicion, deviceChannel) {
  if (!deviceEdicion || deviceEdicion === "SIN_ASIGNAR") return null;
  const lastRow = shRel.getLastRow();
  if (lastRow < 2) return null;

  const map = getHeaderMap_(shRel);
  const rows = shRel.getRange(2, 1, lastRow - 1, shRel.getLastColumn()).getValues();
  let best = null;

  for (let i = 0; i < rows.length; i++) {
    const estado = String(rows[i][map["estado"]] || "").trim().toUpperCase();
    if (estado !== "ACTIVA") continue;

    if (map["edicion"] !== undefined) {
      const relEdicion = String(rows[i][map["edicion"]] || "").trim().toUpperCase();
      if (relEdicion !== deviceEdicion && relEdicion !== "TODAS") continue;
    }

    const canal = String(rows[i][map["canal"]] || "STABLE").trim().toUpperCase();
    const allowed = (deviceChannel === "BETA")
      ? (canal === "BETA" || canal === "STABLE")
      : (canal === "STABLE");
    if (!allowed) continue;

    const vCode = parseInt(rows[i][map["version_code"]] || "0", 10) || 0;
    const apkUrl = String(rows[i][map["apk_url"]] || "").trim();
    if (vCode <= 0 || !apkUrl) continue;

    if (!best || vCode > best.version_code) {
      best = {
        version_code: vCode,
        version_name: String(rows[i][map["version_name"]] || vCode).trim().replace(",", "."),
        apk_url: apkUrl,
        notas_version: String(rows[i][map["notas_version"]] || "").trim()
      };
    }
  }
  return best;
}

function appendLogRow_(shLog, fecha, deviceId, cliente, verRep, otaOfrecida, detalle) {
  const rowIdx = findFirstEmptyRow_(shLog, 1);
  shLog.getRange(rowIdx, 1, 1, 6).setValues([[fecha, deviceId, cliente, verRep, otaOfrecida, detalle]]);
  const lastRow = shLog.getLastRow();
  if (lastRow > MAX_LOGS + 1) {
    shLog.deleteRows(2, lastRow - (MAX_LOGS + 1));
  }
}

function findFirstEmptyRow_(sheet, keyCol) {
  const lastRow = sheet.getLastRow();
  if (lastRow < 2) return 2;
  const values = sheet.getRange(2, keyCol, lastRow - 1, 1).getValues();
  for (let i = 0; i < values.length; i++) {
    if (String(values[i][0] || "").trim() === "") return i + 2;
  }
  return lastRow + 1;
}

function ensureSheet_(ss, name, headers) {
  let sh = ss.getSheetByName(name);
  if (!sh) {
    sh = ss.insertSheet(name);
    sh.appendRow(headers);
    sh.getRange(1, 1, 1, headers.length).setFontWeight("bold");
    sh.setFrozenRows(1);
  }
  return sh;
}

function ensureColumn_(sheet, colName) {
  const map = getHeaderMap_(sheet);
  if (map[colName.toLowerCase()] === undefined) {
    const newCol = sheet.getLastColumn() + 1;
    const cell = sheet.getRange(1, newCol);
    cell.setValue(colName).setFontWeight("bold");
  }
}

function getHeaderMap_(sheet) {
  const lastCol = Math.max(1, sheet.getLastColumn());
  const headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  const map = {};
  for (let c = 0; c < headers.length; c++) {
    const key = String(headers[c] || "").trim().toLowerCase();
    if (key) map[key] = c;
  }
  return map;
}

function jsonResponse_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
