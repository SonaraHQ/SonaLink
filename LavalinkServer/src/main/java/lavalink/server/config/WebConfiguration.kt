package lavalink.server.config

import dev.arbjerg.lavalink.api.RestInterceptor
import dev.arbjerg.lavalink.protocol.v4.json
import org.springframework.context.annotation.Configuration
import org.springframework.http.converter.HttpMessageConverters
import org.springframework.http.converter.StringHttpMessageConverter
import org.springframework.http.converter.json.KotlinSerializationJsonHttpMessageConverter
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.json.JsonMapper


@Configuration
@EnableWebMvc
class WebConfiguration(private val interceptors: List<RestInterceptor>) : WebMvcConfigurer {

    override fun configureMessageConverters(builder: HttpMessageConverters.ServerBuilder) {
        builder.withStringConverter(StringHttpMessageConverter())
            .withKotlinSerializationJsonConverter(KotlinSerializationJsonHttpMessageConverter(json))
            .withJsonConverter(JacksonJsonHttpMessageConverter(JsonMapper.builder().enable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)))
    }

    override fun addInterceptors(registry: InterceptorRegistry) {
        interceptors.forEach { registry.addInterceptor(it) }
    }

}
