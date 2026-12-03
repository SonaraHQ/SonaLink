package lavalink.server.config

import lavalink.server.info.AppInfo
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RequestAuthorizationFilterTest {

    @Autowired
    lateinit var mvc: MockMvc

    @Autowired
    lateinit var serverConfig: ServerConfig

    @Autowired
    lateinit var appInfo: AppInfo

    @Test
    fun unauthenticatedRequest_Fail() {
        mvc.perform(get("/v4/loadtracks"))
            .andExpect(status().isUnauthorized())
    }

    @Test
    fun wrongAuthenticatedRequest_Fail() {
        mvc.perform(get("/v4/loadtracks").header("Authorization", serverConfig.password + "foo"))
            .andExpect(status().isForbidden())
    }

    @Test
    fun authenticatedRequest_Success() {
        mvc.perform(get("/version").header("Authorization", requireNotNull(serverConfig.password)))
            .andExpect(status().isOk())
            .andExpect(content().string(appInfo.versionBuild))
    }
}
