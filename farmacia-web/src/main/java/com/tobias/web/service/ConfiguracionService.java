package com.tobias.web.service;

import com.tobias.dao.ConfiguracionDao;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Configuración editable desde la pantalla Configuración, con valores por defecto y validación. */
@Service
public class ConfiguracionService {

  public static final String NOMBRE = "farmacia.nombre";
  public static final String DIRECCION = "farmacia.direccion";
  public static final String TELEFONO = "farmacia.telefono";
  public static final String DIAS_VENCIMIENTO = "alertas.dias_vencimiento";
  public static final String ALERTA_STOCK_BAJO = "alertas.stock_bajo";
  public static final String STOCK_MINIMO_DEFAULT = "stock.minimo_default";

  private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
  static {
    DEFAULTS.put(NOMBRE, "Farmacia Principal");
    DEFAULTS.put(DIRECCION, "");
    DEFAULTS.put(TELEFONO, "");
    DEFAULTS.put(DIAS_VENCIMIENTO, "30");
    DEFAULTS.put(ALERTA_STOCK_BAJO, "true");
    DEFAULTS.put(STOCK_MINIMO_DEFAULT, "10");
  }

  private final ConfiguracionDao dao;

  public ConfiguracionService(ConfiguracionDao dao) {
    this.dao = dao;
  }

  /** Todas las claves conocidas, con su valor guardado o el valor por defecto. */
  public Map<String, String> leer() throws Exception {
    Map<String, String> out = new LinkedHashMap<>(DEFAULTS);
    dao.todas().forEach((k, v) -> { if (DEFAULTS.containsKey(k) && v != null) out.put(k, v); });
    return out;
  }

  public Map<String, String> defaults() {
    return new LinkedHashMap<>(DEFAULTS);
  }

  /** Valida y guarda. Solo acepta claves conocidas. */
  public Map<String, String> guardar(Map<String, String> cambios) throws Exception {
    Map<String, String> limpio = new LinkedHashMap<>();
    for (Map.Entry<String, String> e : cambios.entrySet()) {
      String k = e.getKey();
      String v = e.getValue() == null ? "" : e.getValue().trim();
      if (!DEFAULTS.containsKey(k)) throw new IllegalArgumentException("Opción desconocida: " + k);
      switch (k) {
        case NOMBRE -> { if (v.isEmpty()) throw new IllegalArgumentException("El nombre de la farmacia no puede estar vacío"); }
        case DIAS_VENCIMIENTO -> entero(v, 1, 365, "Los días de alerta deben estar entre 1 y 365");
        case STOCK_MINIMO_DEFAULT -> entero(v, 0, 1_000_000, "El stock mínimo por defecto debe ser 0 o más");
        case ALERTA_STOCK_BAJO -> { if (!v.equals("true") && !v.equals("false")) throw new IllegalArgumentException("Valor inválido para alertas de stock bajo"); }
        default -> { if (v.length() > 255) throw new IllegalArgumentException("Texto demasiado largo"); }
      }
      limpio.put(k, v);
    }
    dao.guardar(limpio);
    return leer();
  }

  public int diasAlertaVencimiento() {
    try {
      return Integer.parseInt(leer().get(DIAS_VENCIMIENTO));
    } catch (Exception e) {
      return 30;
    }
  }

  public boolean alertaStockBajo() {
    try {
      return Boolean.parseBoolean(leer().get(ALERTA_STOCK_BAJO));
    } catch (Exception e) {
      return true;
    }
  }

  private static void entero(String v, int min, int max, String error) {
    try {
      int n = Integer.parseInt(v);
      if (n < min || n > max) throw new IllegalArgumentException(error);
    } catch (NumberFormatException ex) {
      throw new IllegalArgumentException(error);
    }
  }
}
