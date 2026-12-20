-- 默认管理员账号（联调用）：13800000000，配合固定验证码 888888 登录。
-- 当前产品没有独立角色表，该账号即默认家庭的 owner；上线前请修改/删除或接入真实短信。
INSERT INTO app_user (id, phone, nickname, status, created_at)
SELECT '00000000-0000-0000-0000-000000000001', '13800000000', '管理员', 'active', CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE phone = '13800000000');

INSERT INTO family (id, name, created_by_user_id, created_at)
SELECT '00000000-0000-0000-0000-000000000002', '默认家庭', u.id, CURRENT_TIMESTAMP
FROM app_user u
WHERE u.phone = '13800000000'
  AND NOT EXISTS (SELECT 1 FROM family WHERE id = '00000000-0000-0000-0000-000000000002');

INSERT INTO family_member (id, family_id, user_id, joined_at)
SELECT '00000000-0000-0000-0000-000000000003',
       '00000000-0000-0000-0000-000000000002', u.id, CURRENT_TIMESTAMP
FROM app_user u
WHERE u.phone = '13800000000'
  AND NOT EXISTS (
      SELECT 1 FROM family_member
      WHERE family_id = '00000000-0000-0000-0000-000000000002'
        AND user_id = u.id
  );
