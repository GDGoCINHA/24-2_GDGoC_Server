package inha.gdgoc.domain.resource.service;

import inha.gdgoc.domain.resource.enums.S3KeyType;
import inha.gdgoc.global.config.s3.S3Properties;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetUrlRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
@RequiredArgsConstructor
public class S3Service {

    private static final Duration PRIVATE_URL_TTL = Duration.ofMinutes(10);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final S3Properties s3Properties;

    public String upload(Long userId, S3KeyType s3key, MultipartFile file) throws IOException {
        UploadFilePolicy.validateType(s3key, file.getOriginalFilename(), file.getContentType());
        UploadFilePolicy.validateContent(file);
        String key = buildKey(userId, s3key, file.getOriginalFilename());

        PutObjectRequest putReq = PutObjectRequest.builder()
            .bucket(s3Properties.getBucket())
            .key(key)
            .contentType(file.getContentType())
            .build();

        s3Client.putObject(putReq, RequestBody.fromInputStream(file.getInputStream(), file.getSize()));
        return key;
    }

    public PresignedUpload createPresignedUpload(
        Long userId,
        S3KeyType s3key,
        String originalFileName,
        String contentType,
        long fileSize
    ) {
        UploadFilePolicy.validateType(s3key, originalFileName, contentType);
        String safeContentType = contentType == null || contentType.isBlank()
            ? "application/octet-stream"
            : contentType;
        String key = buildKey(userId, s3key, originalFileName);
        PutObjectRequest putReq = PutObjectRequest.builder()
            .bucket(s3Properties.getBucket())
            .key(key)
            .contentType(safeContentType)
            // 크기까지 서명해야 신고한 크기와 다른 파일을 S3 가 거절한다.
            .contentLength(fileSize)
            .build();
        PutObjectPresignRequest presignReq = PutObjectPresignRequest.builder()
            .signatureDuration(Duration.ofMinutes(5))
            .putObjectRequest(putReq)
            .build();
        PresignedPutObjectRequest presignedReq = s3Presigner.presignPutObject(presignReq);
        return new PresignedUpload(key, presignedReq.url().toExternalForm());
    }

    public String getS3FileUrl(String key) {
        return s3Client.utilities()
            .getUrl(GetUrlRequest.builder().bucket(s3Properties.getBucket()).key(key).build())
            .toExternalForm();
    }

    /**
     * 개인정보가 담긴 파일(지원서·증빙)을 여는 짧은 서명 URL. 만료되므로 저장하지 말고 응답을 만들 때마다 부른다.
     *
     * @param stored S3 키, 또는 과거 데이터처럼 전체 URL. 우리 버킷이 아닌 URL 은 그대로 돌려준다
     */
    public String getPrivateFileUrl(String stored) {
        String key = stored;
        if (stored.startsWith("http://") || stored.startsWith("https://")) {
            String bucketUrl = getS3FileUrl("_").replaceAll("_$", "");
            if (!stored.startsWith(bucketUrl)) {
                return stored;
            }
            key = URLDecoder.decode(
                stored.substring(bucketUrl.length()).replace("+", "%2B"), StandardCharsets.UTF_8);
        }
        GetObjectRequest getReq = GetObjectRequest.builder()
            .bucket(s3Properties.getBucket())
            .key(key)
            .responseContentDisposition("attachment")
            .build();
        return s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
            .signatureDuration(PRIVATE_URL_TTL)
            .getObjectRequest(getReq)
            .build()).url().toExternalForm();
    }

    /**
     * 객체의 크기를 바이트로 반환한다. 키가 없으면 null.
     *
     * <p>presigned 업로드는 서버가 완료를 알 수 없으므로, 첨부를 저장하기 전에 이 호출로 실제 업로드 여부를 확인한다.
     */
    public Long getObjectSize(String key) {
        try {
            HeadObjectResponse res = s3Client.headObject(
                HeadObjectRequest.builder().bucket(s3Properties.getBucket()).key(key).build());
            return res.contentLength();
        } catch (NoSuchKeyException e) {
            // HeadObject는 응답 본문이 없어 SDK가 <Code>를 못 읽는데, DefaultS3BaseClientBuilder가 기본
            // 등록하는 ExceptionTranslationInterceptor가 이를 보정해 404를 NoSuchKeyException으로 바꿔준다.
            return null;
        }
    }

    private String buildKey(Long userId, S3KeyType s3key, String originalFileName) {
        String safeFileName = originalFileName == null || originalFileName.isBlank()
            ? "file"
            : originalFileName.replaceAll("[\\\\/]", "_");
        String fileName = UUID.randomUUID() + "-" + safeFileName;
        return s3key.prefixOf(userId) + fileName;
    }

    public record PresignedUpload(String key, String uploadUrl) {
    }
}
