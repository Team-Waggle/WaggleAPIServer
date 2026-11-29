package io.waggle.waggleapiserver.support

import io.waggle.waggleapiserver.domain.application.Application
import io.waggle.waggleapiserver.domain.application.ApplicationRead
import io.waggle.waggleapiserver.domain.application.repository.ApplicationReadRepository
import io.waggle.waggleapiserver.domain.application.repository.ApplicationRepository
import io.waggle.waggleapiserver.domain.auth.service.AuthService
import io.waggle.waggleapiserver.domain.bookmark.Bookmark
import io.waggle.waggleapiserver.domain.bookmark.BookmarkId
import io.waggle.waggleapiserver.domain.bookmark.BookmarkType
import io.waggle.waggleapiserver.domain.bookmark.repository.BookmarkRepository
import io.waggle.waggleapiserver.domain.comment.Comment
import io.waggle.waggleapiserver.domain.comment.repository.CommentRepository
import io.waggle.waggleapiserver.domain.comment.service.CommentService
import io.waggle.waggleapiserver.domain.follow.Follow
import io.waggle.waggleapiserver.domain.follow.repository.FollowRepository
import io.waggle.waggleapiserver.domain.like.Like
import io.waggle.waggleapiserver.domain.like.LikeId
import io.waggle.waggleapiserver.domain.like.LikeType
import io.waggle.waggleapiserver.domain.like.repository.LikeRepository
import io.waggle.waggleapiserver.domain.like.service.LikeService
import io.waggle.waggleapiserver.domain.member.Member
import io.waggle.waggleapiserver.domain.member.MemberRole
import io.waggle.waggleapiserver.domain.member.repository.MemberRepository
import io.waggle.waggleapiserver.domain.notification.Notification
import io.waggle.waggleapiserver.domain.notification.NotificationType
import io.waggle.waggleapiserver.domain.notification.repository.NotificationRepository
import io.waggle.waggleapiserver.domain.post.Post
import io.waggle.waggleapiserver.domain.post.repository.PostRepository
import io.waggle.waggleapiserver.domain.post.service.PostService
import io.waggle.waggleapiserver.domain.recruitment.Recruitment
import io.waggle.waggleapiserver.domain.recruitment.repository.RecruitmentRepository
import io.waggle.waggleapiserver.domain.team.Team
import io.waggle.waggleapiserver.domain.team.enums.WorkMode
import io.waggle.waggleapiserver.domain.team.repository.TeamRepository
import io.waggle.waggleapiserver.domain.team.service.TeamService
import io.waggle.waggleapiserver.domain.term.UserTermAgreement
import io.waggle.waggleapiserver.domain.term.repository.UserTermAgreementRepository
import io.waggle.waggleapiserver.domain.user.User
import io.waggle.waggleapiserver.domain.user.enums.Position
import io.waggle.waggleapiserver.domain.user.enums.Skill
import io.waggle.waggleapiserver.domain.user.repository.UserRepository
import io.waggle.waggleapiserver.domain.user.service.UserService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

abstract class CascadeIntegrationTestSupport : IntegrationTestSupport() {
    // StorageClient(S3)와 AuthService(Redis)는 cascade 검증과 무관한 외부 부수효과라 목으로 대체
    @MockitoBean
    protected lateinit var storageClient: io.waggle.waggleapiserver.common.storage.StorageClient

    @MockitoBean
    protected lateinit var authService: AuthService

    @Autowired
    protected lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    protected lateinit var databaseCleaner: DatabaseCleaner

    @Autowired
    protected lateinit var teamService: TeamService

    @Autowired
    protected lateinit var postService: PostService

    @Autowired
    protected lateinit var userService: UserService

    @Autowired
    protected lateinit var userRepository: UserRepository

    @Autowired
    protected lateinit var teamRepository: TeamRepository

    @Autowired
    protected lateinit var memberRepository: MemberRepository

    @Autowired
    protected lateinit var postRepository: PostRepository

    @Autowired
    protected lateinit var commentService: CommentService

    @Autowired
    protected lateinit var commentRepository: CommentRepository

    @Autowired
    protected lateinit var recruitmentRepository: RecruitmentRepository

    @Autowired
    protected lateinit var applicationRepository: ApplicationRepository

    @Autowired
    protected lateinit var applicationReadRepository: ApplicationReadRepository

    @Autowired
    protected lateinit var bookmarkRepository: BookmarkRepository

    @Autowired
    protected lateinit var likeService: LikeService

    @Autowired
    protected lateinit var likeRepository: LikeRepository

    @Autowired
    protected lateinit var notificationRepository: NotificationRepository

    @Autowired
    protected lateinit var followRepository: FollowRepository

    @Autowired
    protected lateinit var userTermAgreementRepository: UserTermAgreementRepository

    @BeforeEach
    @AfterEach
    fun cleanDatabase() {
        databaseCleaner.clean()
    }

    protected fun count(
        sql: String,
        vararg args: Any,
    ): Long = jdbcTemplate.queryForObject(sql, Long::class.java, *args)!!

    protected fun createUser(name: String): User =
        userRepository.save(
            User(
                provider = "google",
                providerId = name,
                email = "$name@test.com",
                profileImageUrl = null,
            ).apply {
                username = name
                position = Position.BACKEND
            },
        )

    protected fun createTeam(leaderId: UUID): Team =
        teamRepository.save(
            Team(
                name = "team-${UUID.randomUUID()}",
                description = "description",
                workMode = WorkMode.ONLINE,
                profileImageUrl = null,
                leaderId = leaderId,
                creatorId = leaderId,
            ),
        )

    protected fun createMember(
        userId: UUID,
        teamId: Long,
        role: MemberRole,
    ): Member =
        memberRepository.save(
            Member(
                userId = userId,
                teamId = teamId,
                position = Position.BACKEND,
                role = role,
            ),
        )

    protected fun createPost(
        userId: UUID,
        teamId: Long,
    ): Post =
        postRepository.save(
            Post(
                title = "title",
                content = "content",
                userId = userId,
                teamId = teamId,
            ),
        )

    protected fun createComment(
        postId: Long,
        userId: UUID,
        parentId: Long? = null,
        content: String = "content",
    ): Comment =
        commentRepository.save(
            Comment(
                postId = postId,
                userId = userId,
                parentId = parentId,
                content = content,
            ),
        )

    protected fun createRecruitment(postId: Long): Recruitment =
        recruitmentRepository.save(
            Recruitment(
                position = Position.BACKEND,
                count = 1,
                postId = postId,
                skills = mutableSetOf(Skill.AWS),
            ),
        )

    protected fun createApplication(
        teamId: Long,
        postId: Long,
        userId: UUID,
    ): Application =
        applicationRepository.save(
            Application(
                position = Position.BACKEND,
                teamId = teamId,
                postId = postId,
                userId = userId,
                detail = null,
            ),
        )

    protected fun createApplicationRead(
        applicationId: Long,
        userId: UUID,
    ): ApplicationRead =
        applicationReadRepository.save(
            ApplicationRead(
                applicationId = applicationId,
                userId = userId,
            ),
        )

    protected fun createBookmark(
        userId: UUID,
        targetId: Long,
        type: BookmarkType,
    ): Bookmark = bookmarkRepository.save(Bookmark(BookmarkId(userId, targetId, type)))

    // LikeService처럼 like_count도 함께 올려야 테스트 데이터가 카운터와 실제 likes 수 일치를 지킴
    protected fun createLike(
        userId: UUID,
        type: LikeType,
        targetId: Long,
    ): Like {
        val like = likeRepository.save(Like(LikeId(type, targetId, userId)))
        val table =
            when (type) {
                LikeType.POST -> "posts"
                LikeType.COMMENT -> "comments"
            }
        jdbcTemplate.update("UPDATE $table SET like_count = like_count + 1 WHERE id = ?", targetId)
        return like
    }

    // like_count가 실제 likes 행 수와 다른 행의 수
    // 삭제되거나 tombstone된 행도 포함하므로 native로 셈
    protected fun countLikeCountMismatches(): Long =
        count(
            """
            SELECT
                (SELECT COUNT(*) FROM posts p
                 WHERE p.like_count <> (SELECT COUNT(*) FROM likes l WHERE l.type = 'POST' AND l.target_id = p.id))
              + (SELECT COUNT(*) FROM comments c
                 WHERE c.like_count <> (SELECT COUNT(*) FROM likes l WHERE l.type = 'COMMENT' AND l.target_id = c.id))
            """,
        )

    protected fun createNotification(
        userId: UUID,
        type: NotificationType,
        metadata: Map<String, Any?>,
    ): Notification =
        notificationRepository.save(
            Notification(
                type = type,
                userId = userId,
                metadata = metadata,
            ),
        )

    protected fun createFollow(
        followerId: UUID,
        followeeId: UUID,
    ): Follow =
        followRepository.save(
            Follow(
                followerId = followerId,
                followeeId = followeeId,
            ),
        )

    protected fun createUserTermAgreement(
        userId: UUID,
        termId: Long,
    ): UserTermAgreement =
        userTermAgreementRepository.save(
            UserTermAgreement(
                userId = userId,
                termId = termId,
            ),
        )
}
