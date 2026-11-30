package io.waggle.waggleapiserver.common.exception

import io.waggle.waggleapiserver.domain.user.UserRole
import io.waggle.waggleapiserver.security.jwt.JwtProvider
import io.waggle.waggleapiserver.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.RequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

@AutoConfigureMockMvc
class InvalidRequestResponseTest : IntegrationTestSupport() {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `쿼리 파라미터 타입 변환 실패는 내부 클래스명 없이 필드만 알린다`() {
        val response = perform(get("/posts").param("positions", "FOO"))

        assertThat(response.get("status").asInt()).isEqualTo(400)
        assertThat(response.get("detail").asString()).isEqualTo("positions: invalid value")
    }

    // 요청 본문은 @CurrentUser보다 먼저 해석되어 존재하지 않는 사용자의 토큰으로도 본문 오류까지 도달함
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            """{"postId":1}                                          | position: required""",
            """{"postId":1,"position":"FOO"}                         | position: invalid value""",
            """{"postId":1,"position":"BACKEND","portfolioUrls":[{}]} | portfolioUrls[0]: invalid value""",
            """{"postId":1,                                          | Malformed JSON request""",
        ],
    )
    fun `읽을 수 없는 요청 본문은 문제가 된 필드를 알린다`(
        body: String,
        detail: String,
    ) {
        val response =
            perform(
                post("/teams/1/applications")
                    .header(
                        "Authorization",
                        "Bearer ${jwtProvider.generateAccessToken(UUID.randomUUID(), UserRole.USER)}",
                    ).contentType(MediaType.APPLICATION_JSON)
                    .content(body),
            )

        assertThat(response.get("status").asInt()).isEqualTo(400)
        assertThat(response.get("code").asString()).isEqualTo("BAD_REQUEST")
        assertThat(response.get("detail").asString()).isEqualTo(detail)
    }

    private fun perform(request: RequestBuilder): JsonNode =
        jsonMapper.readTree(
            mockMvc
                .perform(request)
                .andReturn()
                .response.contentAsString,
        )
}
