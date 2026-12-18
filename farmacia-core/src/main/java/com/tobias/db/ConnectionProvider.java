package com.tobias.db;

import java.sql.Connection;

/** Fuente de conexiones. Permite usar el DataSource de Spring en la web y Db.get() en desktop/tests. */
@FunctionalInterface
public interface ConnectionProvider {
  Connection get() throws Exception;
}
