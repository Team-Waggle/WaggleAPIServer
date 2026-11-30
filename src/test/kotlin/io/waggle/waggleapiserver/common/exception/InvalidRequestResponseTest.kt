package io.waggle.waggleapiserver.common.exception

import io.waggle.waggleapiserver.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.RequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

@AutoConfigureMockMvc
class InvalidRequestResponseTest : IntegrationTestSupport() {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `쿼리 파라미터 타입 변환 실패는 내부 클래스명 없이 필드만 알린다`() {
        val response = perform(get("/posts").param("positions", "FOO"))

        assertThat(response.get("status").asInt()).isEqualTo(400)
        assertThat(response.get("detail").asString()).isEqualTo("positions: invalid value")
    }

    private fun perform(request: RequestBuilder): JsonNode =
        jsonMapper.readTree(
            mockMvc
                .perform(request)
                .andReturn()
                .response.contentAsString,
        )
}
