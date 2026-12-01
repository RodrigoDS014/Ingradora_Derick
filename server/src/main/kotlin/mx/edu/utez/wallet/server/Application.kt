package mx.edu.utez.wallet.server

import kotlinx.serialization.json.Json
import mx.edu.utez.wallet.core.WalletEngine
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.DependsOn
import org.springframework.http.converter.HttpMessageConverters
import org.springframework.http.converter.json.KotlinSerializationJsonHttpMessageConverter
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import javax.sql.DataSource

@SpringBootApplication
class WalletApplication : WebMvcConfigurer {
    // La app y el servidor comparten los mismos modelos y el mismo serializador JSON.
    override fun configureMessageConverters(builder: HttpMessageConverters.ServerBuilder) {
        builder.withKotlinSerializationJsonConverter(KotlinSerializationJsonHttpMessageConverter(Json { encodeDefaults = true }))
    }

    // Espera a que schema.sql haya creado las tablas antes de leerlas.
    @Bean @DependsOn("dataSourceScriptDatabaseInitializer")
    fun stateStore(jdbc: JdbcTemplate, transaction: TransactionTemplate, dataSource: DataSource) =
        PostgresStateStore(jdbc, transaction, dataSource)

    @Bean fun walletEngine(store: PostgresStateStore) = WalletEngine(store)
}

fun main(args: Array<String>) {
    runApplication<WalletApplication>(*args)
}
