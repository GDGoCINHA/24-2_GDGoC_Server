package inha.gdgoc.domain.resource.service;

import inha.gdgoc.domain.resource.enums.S3KeyType;
import inha.gdgoc.domain.resource.exception.ResourceErrorCode;
import inha.gdgoc.domain.resource.exception.ResourceException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

/**
 * 용도({@link S3KeyType})별로 올릴 수 있는 파일 형식.
 *
 * <p>업로드한 파일은 브라우저가 직접 연다. html·svg 처럼 스크립트를 실행하는 형식을 받으면 우리 버킷이 피싱·XSS 배포처가
 * 되므로, 막을 형식이 아니라 <b>받을 형식</b>만 적는다.
 */
final class UploadFilePolicy {

    private static final String OCTET_STREAM = "application/octet-stream";

    /** 확장자 → 브라우저가 보내는 MIME. octet-stream 은 내려받기만 되므로 모든 확장자에 허용한다. */
    private static final Map<String, Set<String>> MIME_TYPES = mimeTypes();

    private static final Set<String> WEB_IMAGES = Set.of("png", "jpg", "jpeg", "webp");
    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg", "webp", "gif", "heic", "heif");
    private static final Set<String> PROOF = Set.of("pdf", "png", "jpg", "jpeg");
    private static final Set<String> APPLICATION =
            Set.of("pdf", "doc", "docx", "ppt", "pptx", "png", "jpg", "jpeg", "zip");

    private UploadFilePolicy() {
    }

    static void validateType(S3KeyType type, String fileName, String contentType) {
        String extension = extensionOf(fileName);
        String mime = contentType == null || contentType.isBlank()
                ? OCTET_STREAM
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);

        boolean allowed = allowedExtensions(type).contains(extension)
                && (OCTET_STREAM.equals(mime) || MIME_TYPES.get(extension).contains(mime));
        if (!allowed) {
            throw new ResourceException(ResourceErrorCode.INVALID_FILE_TYPE);
        }
    }

    /** 서버를 거치는 업로드는 앞부분 바이트까지 본다. 이름과 Content-Type 은 보내는 쪽이 마음대로 적는다. */
    static void validateContent(MultipartFile file) throws IOException {
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(12);
        }
        boolean matches = switch (extensionOf(file.getOriginalFilename())) {
            case "png" -> startsWith(head, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
            case "jpg", "jpeg" -> startsWith(head, 0xFF, 0xD8, 0xFF);
            case "gif" -> startsWith(head, 'G', 'I', 'F', '8');
            case "webp" -> startsWith(head, 'R', 'I', 'F', 'F') && "WEBP".equals(ascii(head, 8));
            case "heic", "heif" -> ascii(head, 4).startsWith("ftyp");
            case "pdf" -> startsWith(head, '%', 'P', 'D', 'F', '-');
            case "docx", "pptx", "xlsx", "hwpx", "zip" -> startsWith(head, 'P', 'K');
            case "doc", "ppt", "xls", "hwp" -> startsWith(head, 0xD0, 0xCF, 0x11, 0xE0);
            // txt·csv 는 정해진 시그니처가 없고, 브라우저도 실행하지 않는다.
            default -> true;
        };
        if (!matches) {
            throw new ResourceException(ResourceErrorCode.INVALID_FILE_TYPE);
        }
    }

    private static Set<String> allowedExtensions(S3KeyType type) {
        return switch (type) {
            case profile, landing -> WEB_IMAGES;
            case study, club, clubActivity, clubPost -> IMAGES;
            case recruitMember -> PROOF;
            case recruitCore -> APPLICATION;
            case boardEvent, boardNotice, boardFree, clubGoal -> MIME_TYPES.keySet();
        };
    }

    private static String extensionOf(String fileName) {
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] head, int... signature) {
        if (head.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((head[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static String ascii(byte[] head, int from) {
        return head.length <= from
                ? ""
                : new String(Arrays.copyOfRange(head, from, head.length), StandardCharsets.US_ASCII);
    }

    private static Map<String, Set<String>> mimeTypes() {
        Map<String, Set<String>> types = new HashMap<>();
        types.put("png", Set.of("image/png"));
        types.put("jpg", Set.of("image/jpeg", "image/jpg"));
        types.put("jpeg", Set.of("image/jpeg", "image/jpg"));
        types.put("webp", Set.of("image/webp"));
        types.put("gif", Set.of("image/gif"));
        types.put("heic", Set.of("image/heic", "image/heif"));
        types.put("heif", Set.of("image/heic", "image/heif"));
        types.put("pdf", Set.of("application/pdf"));
        types.put("doc", Set.of("application/msword"));
        types.put("docx", Set.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        types.put("ppt", Set.of("application/vnd.ms-powerpoint"));
        types.put("pptx", Set.of("application/vnd.openxmlformats-officedocument.presentationml.presentation"));
        types.put("xls", Set.of("application/vnd.ms-excel"));
        types.put("xlsx", Set.of("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        types.put("hwp", Set.of("application/x-hwp", "application/haansofthwp", "application/vnd.hancom.hwp"));
        types.put("hwpx", Set.of("application/haansofthwpx", "application/vnd.hancom.hwpx", "application/hwp+zip"));
        types.put("txt", Set.of("text/plain"));
        types.put("csv", Set.of("text/csv", "text/plain", "application/vnd.ms-excel"));
        types.put("zip", Set.of("application/zip", "application/x-zip-compressed", "application/x-zip"));
        return Map.copyOf(types);
    }
}
