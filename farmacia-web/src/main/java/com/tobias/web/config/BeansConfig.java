package com.tobias.web.config;

import com.tobias.dao.ConfiguracionDao;
import com.tobias.dao.LiquidacionDao;
import com.tobias.db.SqliteUsuariosLegacyFix;
import com.tobias.dao.ProductDao;
import com.tobias.dao.UsuarioDao;
import com.tobias.service.AuthService;
import com.tobias.service.LiquidacionService;
import com.tobias.service.StockService;
import com.tobias.service.liquidacion.LiquidacionParametros;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.time.ZoneId;

@Configuration
public class BeansConfig {

    @Bean
    public UsuarioDao usuarioDao(DataSource dataSource) {
        return new UsuarioDao(dataSource::getConnection);
    }

    @Bean
    public ProductDao productDao(DataSource dataSource) {
        return new ProductDao(dataSource::getConnection);
    }

    @Bean
    public AuthService authService(UsuarioDao usuarioDao) {
        return new AuthService(usuarioDao);
    }

    @Bean
    public StockService stockService(DataSource dataSource) {
        return new StockService(dataSource::getConnection);
    }

    @Bean
    public ConfiguracionDao configuracionDao(DataSource dataSource) {
        return new ConfiguracionDao(dataSource::getConnection);
    }

    /** Callback de Flyway: repara bases SQLite viejas antes de V6 (Spring Boot lo registra solo). */
    @Bean
    public SqliteUsuariosLegacyFix sqliteUsuariosLegacyFix() {
        return new SqliteUsuariosLegacyFix();
    }

    @Bean
    public LiquidacionDao liquidacionDao(DataSource dataSource) {
        return new LiquidacionDao(dataSource::getConnection);
    }

    @Bean
    public LiquidacionService liquidacionService(
            LiquidacionDao liquidacionDao,
            @Value("${farmacia.liquidacion.dias-horizonte:30}") int diasHorizonte,
            @Value("${farmacia.liquidacion.ventana-demanda-dias:90}") int ventanaDemandaDias,
            @Value("${farmacia.liquidacion.scheduler.zone:America/Argentina/Buenos_Aires}") String zona) {
        return new LiquidacionService(liquidacionDao,
                new LiquidacionParametros(diasHorizonte, ventanaDemandaDias, LiquidacionParametros.TRAMOS_DEFAULT),
                ZoneId.of(zona));
    }
}
