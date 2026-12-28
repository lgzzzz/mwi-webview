package com.lgz.mwishell.update;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;

import javax.net.ssl.SSLException;

/** Maps transport exceptions to short, user-facing Chinese messages. */
final class UpdateErrors {

    private UpdateErrors() {
    }

    static String describe(IOException error) {
        if (error instanceof SocketTimeoutException) {
            return "连接更新服务器超时，请检查网络后重试";
        }
        if (error instanceof UnknownHostException) {
            return "无法解析更新服务器地址，请检查网络后重试";
        }
        if (error instanceof ConnectException || error instanceof NoRouteToHostException) {
            return "无法连接更新服务器，请检查网络后重试";
        }
        String detail = error.getMessage();
        if (error instanceof UnknownServiceException
                || (detail != null && detail.contains("CLEARTEXT"))) {
            return "系统禁止了到更新服务器的明文连接";
        }
        if (error instanceof SSLException) {
            return "安全连接失败，请检查网络后重试";
        }
        return "网络错误：" + (detail == null || detail.isEmpty()
                ? error.getClass().getSimpleName() : detail);
    }
}
