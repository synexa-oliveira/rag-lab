package br.com.synexa.raglab;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Todo contexto de teste: Postgres com pgvector de verdade e o gerador falso (o de verdade só existe
 * no perfil "local" e gastaria a assinatura).
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(GeradorFalso.Configuracao.class)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:0.8.7-pg17").asCompatibleSubstituteFor("postgres"));
	}

}
