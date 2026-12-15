package com.yunshu.zhixue.modules.system.dto;

import java.util.List;

/**
 * 权限树分组节点（A-L04），组节点不下发 checked。
 */
public record PermissionTreeGroup(Long id, String name, String code, List<PermissionTreeItem> permissions) {
}
