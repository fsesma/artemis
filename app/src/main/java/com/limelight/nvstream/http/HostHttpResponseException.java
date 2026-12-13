package com.limelight.nvstream.http;

import java.io.IOException;

public class HostHttpResponseException extends IOException {
    private static final long serialVersionUID = 1543508830807804222L;
    
    private int errorCode;
    private String errorMsg;
    
    public HostHttpResponseException(int errorCode, String errorMsg) {
        this.errorCode = errorCode;
        this.errorMsg = errorMsg;
    }
    
    public int getErrorCode() {
        return errorCode;
    }
    
    public String getErrorMessage() {
        return errorMsg;
    }
    
    @Override
    public String getMessage() {
        // PULSAR: capa nvstream sin acceso a recursos; texto visible traducido aquí.
        return "El PC devolvió un error: "+errorMsg+" (código de error: "+errorCode+")";
    }
}
