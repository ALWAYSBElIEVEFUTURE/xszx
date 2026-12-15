package com.yunshu.zhixue.security;

import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * 管理端权限点切面：按当前管理员权限码集合校验 @RequirePermission。
 * 权限码集合由管理端 JWT 过滤器按请求从数据库装载。
 */
@Aspect
@Component
public class PermissionAspect {

    @Before("@annotation(com.yunshu.zhixue.security.RequirePermission) || @within(com.yunshu.zhixue.security.RequirePermission)")
    public void checkPermission(JoinPoint joinPoint) {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        RequirePermission annotation = method.getAnnotation(RequirePermission.class);
        if (annotation == null) {
            annotation = joinPoint.getTarget().getClass().getAnnotation(RequirePermission.class);
        }
        if (annotation == null) {
            return;
        }
        LoginUser loginUser = SecurityUtils.getCurrentUser();
        if (!loginUser.hasPermission(annotation.value())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
