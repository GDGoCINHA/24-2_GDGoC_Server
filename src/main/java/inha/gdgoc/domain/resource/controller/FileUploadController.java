package inha.gdgoc.domain.resource.controller;

import io.swagger.v3.oas.annotations.Operation;
import inha.gdgoc.domain.resource.enums.S3KeyType;
import inha.gdgoc.domain.resource.service.ResourceService;
import inha.gdgoc.domain.resource.service.S3Service;
import inha.gdgoc.global.dto.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/fileupload")
@RequiredArgsConstructor
public class FileUploadController {

    private final ResourceService resourceService;
    private final S3Service s3Service;

    private record UploadResponse(String url) {}

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "파일 업로드", description = "multipart/form-data로 파일 업로드 후 S3 URL 반환")
    public ResponseEntity<ApiResponse<UploadResponse, Void>> upload(
        Authentication authentication,
        @RequestPart("file") MultipartFile file
    ) {
        String key = resourceService.uploadImage(authentication, file, S3KeyType.study).getS3Key();
        String url = s3Service.getS3FileUrl(key);
        return ResponseEntity.ok(ApiResponse.ok("OK", new UploadResponse(url)));
    }
}


