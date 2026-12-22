package com.web.sms.exception;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
public class ApiErrorResponse {
    private LocalDateTime timestamp;
    private int status;
    private String message;
    private String path;
    private String code;
    public ApiErrorResponse() {}
    public ApiErrorResponse(LocalDateTime timestamp, int status, String message, String path) {
        this.timestamp = timestamp;
        this.status = status;
        this.message = message;
        this.path = path;
    }
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
    public int getStatus() { return status; }
    public void setStatus(int status) { this.status = status; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
