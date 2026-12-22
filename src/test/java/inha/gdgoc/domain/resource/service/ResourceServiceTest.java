package inha.gdgoc.domain.resource.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import inha.gdgoc.domain.auth.service.AuthService;
import inha.gdgoc.domain.resource.dto.request.PresignedUploadRequest;
import inha.gdgoc.domain.resource.dto.response.PresignedUploadResponse;
import inha.gdgoc.domain.resource.enums.S3KeyType;
import inha.gdgoc.domain.resource.exception.ResourceException;
import inha.gdgoc.global.config.s3.S3Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** 서명은 로컬 계산이라 네트워크 없이 실제 S3Presigner 로 검증한다. */
class ResourceServiceTest {

    private final S3Client s3Client = mock(S3Client.class);
    private S3Service s3Service;
    private ResourceService resourceService;

    @BeforeEach
    void setUp() {
        S3Properties properties = new S3Properties();
        properties.setBucket("test-bucket");
        S3Presigner presigner = S3Presigner.builder()
                .region(Region.AP_NORTHEAST_2)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test", "test")))
                .build();
        AuthService authService = mock(AuthService.class);
        when(authService.getAuthenticationUserId(any())).thenReturn(7L);
        when(s3Client.utilities())
                .thenReturn(S3Utilities.builder().region(Region.AP_NORTHEAST_2).build());
        s3Service = new S3Service(s3Client, presigner, properties);
        resourceService = new ResourceService(s3Service, authService);
    }

    @ParameterizedTest
    @CsvSource({
        "a.html, text/html, boardFree",
        "a.svg, image/svg+xml, boardFree",
        "a.php, application/octet-stream, recruitCore",
        "a.jsp, application/octet-stream, recruitCore",
        "a.png, text/html, boardFree",
        "a.html, image/png, boardFree",
        "a, application/octet-stream, recruitCore",
        "a.html., application/octet-stream, recruitCore",
        "a.zip, application/zip, profile",
        "a.pdf, application/pdf, club",
        "a.zip, application/zip, recruitMember"
    })
    void presignedUpload_rejectsDisallowedType(String name, String contentType, S3KeyType type) {
        assertThatThrownBy(() -> presign(name, contentType, 10L, type))
                .isInstanceOf(ResourceException.class);
    }

    @ParameterizedTest
    @CsvSource({
        "이력서.PDF, application/pdf, recruitCore",
        "a.docx, application/vnd.openxmlformats-officedocument.wordprocessingml.document, recruitCore",
        "a.zip, application/x-zip-compressed, recruitCore",
        "a.zip, application/octet-stream, recruitCore",
        "증빙.jpg, image/jpeg, recruitMember",
        "image.png, image/png, boardNotice",
        "a.hwp, application/x-hwp, boardNotice",
        "a.webp, image/webp, landing",
        "a.jpeg, image/jpeg, clubPost",
        "a.pdf, application/pdf, clubGoal"
    })
    void presignedUpload_acceptsTypesTheWebSends(String name, String contentType, S3KeyType type) {
        assertThat(presign(name, contentType, 10L, type).key()).startsWith("user/7/" + type.getValue() + "/");
    }

    /** 크기를 서명하지 않으면 1바이트라고 신고하고 몇 GB 를 올릴 수 있다. */
    @Test
    void presignedUpload_signsContentLength() {
        assertThat(presign("a.png", "image/png", 10L, S3KeyType.boardFree).uploadUrl())
                .contains("content-length")
                .contains("content-type");
    }

    @Test
    void multipartUpload_rejectsHtmlDisguisedAsPng() {
        MockMultipartFile disguised = new MockMultipartFile(
                "file", "a.png", "image/png", "<html><script>1</script></html>".getBytes());

        assertThatThrownBy(() -> resourceService.uploadImage(null, disguised, S3KeyType.club))
                .isInstanceOf(ResourceException.class);
        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void multipartUpload_acceptsRealPng() {
        MockMultipartFile png = new MockMultipartFile("file", "a.png", "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0});

        assertThat(resourceService.uploadImage(null, png, S3KeyType.club).getS3Key())
                .startsWith("user/7/club/");
    }

    @Test
    void privateFileUrl_isSignedAndExpires() {
        assertThat(s3Service.getPrivateFileUrl("user/7/recruit/core/a.pdf"))
                .contains("user/7/recruit/core/a.pdf", "X-Amz-Signature=", "X-Amz-Expires=600");
    }

    /** 예전 부원 지원서는 키가 아니라 전체 URL 로 저장돼 있다. */
    @Test
    void privateFileUrl_signsLegacyUrlOfOurBucket() {
        String key = "user/0/recruit/member/uuid-내 증빙+1.pdf";

        String fromLegacy = s3Service.getPrivateFileUrl(s3Service.getS3FileUrl(key));

        assertThat(fromLegacy).contains("X-Amz-Signature=");
        assertThat(fromLegacy.split("\\?")[0]).isEqualTo(s3Service.getPrivateFileUrl(key).split("\\?")[0]);
    }

    @Test
    void privateFileUrl_keepsForeignUrl() {
        assertThat(s3Service.getPrivateFileUrl("https://cdn.example.com/legacy.pdf"))
                .isEqualTo("https://cdn.example.com/legacy.pdf");
    }

    private PresignedUploadResponse presign(String name, String contentType, long size, S3KeyType type) {
        return resourceService.createPresignedUpload(
                null, new PresignedUploadRequest(name, contentType, size, type));
    }
}
