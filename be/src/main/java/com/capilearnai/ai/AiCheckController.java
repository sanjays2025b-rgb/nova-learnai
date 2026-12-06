package com.capilearnai.ai;

import com.capilearnai.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The teacher portal's AI check (under /api/teacher, so teachers only). */
@RestController
@RequestMapping("/api/teacher/ai-check")
public class AiCheckController {

    public record StartRequest(@NotEmpty(message = "Choose at least one model") @Size(max = 6, message = "At most 6 models")
                               List<String> models) {
    }

    private final AiCheckService checks;

    public AiCheckController(AiCheckService checks) {
        this.checks = checks;
    }

    @GetMapping
    public ApiResponse<AiCheckService.Overview> overview() {
        return ApiResponse.ok(checks.overview());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<AiCheckService.Run> start(@Valid @RequestBody StartRequest request) {
        return ApiResponse.ok(checks.start(request.models()));
    }

    @GetMapping("/runs/{id}")
    public ApiResponse<AiCheckService.Run> run(@PathVariable String id) {
        return ApiResponse.ok(checks.run(id));
    }
}
