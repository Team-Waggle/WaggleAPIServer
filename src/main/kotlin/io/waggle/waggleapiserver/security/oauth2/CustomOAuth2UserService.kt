package io.waggle.waggleapiserver.security.oauth2

import io.waggle.waggleapiserver.common.exception.BusinessException
import io.waggle.waggleapiserver.common.exception.ErrorCode
import io.waggle.waggleapiserver.common.util.logger
import io.waggle.waggleapiserver.domain.follow.repository.FollowRepository
import io.waggle.waggleapiserver.domain.user.User
import io.waggle.waggleapiserver.domain.user.repository.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.oauth2.core.user.OAuth2User
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CustomOAuth2UserService(
    private val followRepository: FollowRepository,
    private val userRepository: UserRepository,
) : DefaultOAuth2UserService() {
    @Transactional
    override fun loadUser(request: OAuth2UserRequest): OAuth2User {
        val oauth2User = super.loadUser(request)
        val userInfo =
            when (val registrationId = request.clientRegistration.registrationId) {
                "google" -> GoogleUserInfo(oauth2User.attributes)

                "kakao" -> KakaoUserInfo(oauth2User.attributes)

                else -> throw oauth2AuthenticationException(
                    ErrorCode.INVALID_INPUT_VALUE,
                    "Unsupported provider: $registrationId",
                )
            }

        val email = userInfo.email
        if (email.isNullOrBlank()) {
            throw oauth2AuthenticationException(
                ErrorCode.OAUTH_EMAIL_MISSING,
                "Email not provided by ${userInfo.provider}",
            )
        }
        if (!userInfo.isEmailVerified) {
            throw oauth2AuthenticationException(
                ErrorCode.OAUTH_EMAIL_NOT_VERIFIED,
                "Email not verified by ${userInfo.provider}",
            )
        }

        val user =
            userRepository.findByProviderAndProviderId(
                userInfo.provider,
                userInfo.providerId,
            ) ?: run {
                val deletedUser =
                    userRepository.findByProviderAndProviderIdAndDeletedAtIsNotNull(
                        userInfo.provider,
                        userInfo.providerId,
                    )
                if (deletedUser != null) {
                    // 복원 전에 확인해야 함
                    // 복원 뒤에 조회하면 자동 flush로 자기 자신도 활성 사용자로 세어짐
                    if (userRepository.existsByEmail(deletedUser.email)) {
                        throw oauth2AuthenticationException(
                            ErrorCode.DUPLICATE_RESOURCE,
                            "Already existing email: ${deletedUser.email}",
                        )
                    }
                    deletedUser.reactivate()
                    followRepository.updateDeletedAtNullByUserIdAndPartnerActive(deletedUser.id)
                    userRepository.save(deletedUser)
                } else {
                    if (userRepository.existsByEmail(email)) {
                        throw oauth2AuthenticationException(
                            ErrorCode.DUPLICATE_RESOURCE,
                            "Already existing email: $email",
                        )
                    }
                    // id를 직접 할당해 save만으로는 INSERT가 커밋 때 나가 이 메서드 밖에서 실패함
                    // 동시 첫 가입의 유니크 위반을 여기서 잡아야 500 대신 로그인 실패로 처리됨
                    try {
                        userRepository.saveAndFlush(
                            User(
                                provider = userInfo.provider,
                                providerId = userInfo.providerId,
                                email = email,
                                profileImageUrl = userInfo.profileImageUrl,
                            ),
                        )
                    } catch (e: DataIntegrityViolationException) {
                        logger.warn("Already signed up with ${userInfo.provider}")
                        throw oauth2AuthenticationException(
                            ErrorCode.UNAUTHORIZED,
                            "Already signed up with ${userInfo.provider}",
                        )
                    }
                }
            }

        val attributes =
            oauth2User.attributes.toMutableMap().apply {
                put("userId", user.id.toString())
                put("email", user.email)
                put("role", user.role.name)
            }

        return DefaultOAuth2User(oauth2User.authorities, attributes, "email")
    }

    private fun oauth2AuthenticationException(
        errorCode: ErrorCode,
        detail: String,
    ): OAuth2AuthenticationException =
        OAuth2AuthenticationException(
            OAuth2Error(errorCode.name, detail, null),
            detail,
            BusinessException(errorCode, detail),
        )
}
