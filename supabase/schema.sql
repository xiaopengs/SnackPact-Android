-- SnackPact（夜宵契约）Supabase PostgreSQL 建表、RLS 安全策略与 RPC
-- 可直接在 Supabase Dashboard -> SQL Editor 中重复执行（脚本幂等）

create extension if not exists "pgcrypto";

-- ============================================================
-- 1. 表结构
-- ============================================================

create table if not exists public.users (
    id uuid primary key references auth.users(id) on delete cascade,
    nickname text not null default '新用户',
    invite_code text unique not null,
    partner_id uuid references public.users(id) on delete set null,
    pair_key text, -- 排序后的 "<min_uuid>_<max_uuid>"，用于双人共享配额主键
    created_at timestamptz not null default now()
);

create table if not exists public.quotas (
    id uuid primary key default gen_random_uuid(),
    pair_key text not null,
    month_key text not null, -- 例如 '2026-12'
    total_quota int not null default 4 check (total_quota between 1 and 30),
    used_count int not null default 0 check (used_count >= 0),
    warn_threshold double precision not null default 0.80 check (warn_threshold between 0.5 and 1.0),
    night_reminder_enabled boolean not null default true,
    updated_at timestamptz not null default now(),
    unique (pair_key, month_key)
);

create table if not exists public.snack_logs (
    id uuid primary key default gen_random_uuid(),
    pair_key text not null,
    user_id uuid not null references public.users(id) on delete cascade,
    author_name text not null,
    note text not null default '夜宵打卡',
    month_key text not null,
    is_undone boolean not null default false,
    created_at timestamptz not null default now()
);

create table if not exists public.weight_logs (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.users(id) on delete cascade,
    weight_kg double precision not null check (weight_kg between 20 and 250),
    recorded_date date not null default current_date,
    note text not null default '',
    -- 录入来源：manual 手动填写 / photo_ocr 拍照 OCR 识别
    source text not null default 'manual' check (source in ('manual', 'photo_ocr')),
    created_at timestamptz not null default now()
);

-- 兼容旧版本：补齐新增列
alter table public.quotas
    add column if not exists night_reminder_enabled boolean not null default true;
alter table public.weight_logs
    add column if not exists source text not null default 'manual';

create index if not exists idx_snack_logs_pair_month_created
    on public.snack_logs (pair_key, month_key, created_at desc);
create index if not exists idx_weight_logs_user_date
    on public.weight_logs (user_id, recorded_date asc);
create index if not exists idx_users_pair_key on public.users (pair_key);

-- ============================================================
-- 2. 行级安全策略（RLS）
-- ============================================================

alter table public.users enable row level security;
alter table public.quotas enable row level security;
alter table public.snack_logs enable row level security;
alter table public.weight_logs enable row level security;

drop policy if exists "users_read_self_or_partner" on public.users;
create policy "users_read_self_or_partner" on public.users
    for select using (id = auth.uid() or partner_id = auth.uid());

drop policy if exists "users_insert_self" on public.users;
create policy "users_insert_self" on public.users
    for insert with check (id = auth.uid());

drop policy if exists "users_update_self" on public.users;
create policy "users_update_self" on public.users
    for update using (id = auth.uid()) with check (id = auth.uid());

drop policy if exists "quotas_read_pair" on public.quotas;
create policy "quotas_read_pair" on public.quotas
    for select using (
        pair_key in (select pair_key from public.users where id = auth.uid())
    );

drop policy if exists "snack_logs_read_pair" on public.snack_logs;
create policy "snack_logs_read_pair" on public.snack_logs
    for select using (
        pair_key in (select pair_key from public.users where id = auth.uid())
    );

-- 体重记录：本人可读写自己的记录；已绑定搭档可查看对方记录，并可代对方新增记录（双人体重同步）
drop policy if exists "weight_logs_manage_self" on public.weight_logs;
drop policy if exists "weight_logs_read_pair" on public.weight_logs;
create policy "weight_logs_read_pair" on public.weight_logs
    for select using (
        user_id = auth.uid()
        or user_id = (select partner_id from public.users where id = auth.uid())
    );

drop policy if exists "weight_logs_insert_pair" on public.weight_logs;
create policy "weight_logs_insert_pair" on public.weight_logs
    for insert with check (
        user_id = auth.uid()
        or user_id = (select partner_id from public.users where id = auth.uid())
    );

drop policy if exists "weight_logs_update_self" on public.weight_logs;
create policy "weight_logs_update_self" on public.weight_logs
    for update using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists "weight_logs_delete_self" on public.weight_logs;
create policy "weight_logs_delete_self" on public.weight_logs
    for delete using (user_id = auth.uid());

-- 防止客户端直接改写 partner_id / pair_key / invite_code 越权读取他人配额：
-- 普通登录角色（authenticated / anon）只能改自己的 nickname，绑定关系统一走 RPC。
create or replace function public.protect_user_pair_columns()
returns trigger
language plpgsql
security invoker
set search_path = public
as $$
begin
    if current_user in ('authenticated', 'anon') then
        if new.partner_id is distinct from old.partner_id
            or new.pair_key is distinct from old.pair_key
            or new.invite_code is distinct from old.invite_code
            or new.id is distinct from old.id then
            raise exception 'partner_id / pair_key / invite_code 只能通过 RPC 修改';
        end if;
    end if;
    return new;
end;
$$;

drop trigger if exists trg_protect_user_pair_columns on public.users;
create trigger trg_protect_user_pair_columns
    before update on public.users
    for each row execute function public.protect_user_pair_columns();

-- 开启 Realtime 实时订阅（幂等：已在 publication 中则跳过）
do $$
begin
    begin
        alter publication supabase_realtime add table public.quotas;
    exception when duplicate_object then null;
    end;
    begin
        alter publication supabase_realtime add table public.snack_logs;
    exception when duplicate_object then null;
    end;
    begin
        alter publication supabase_realtime add table public.weight_logs;
    exception when duplicate_object then null;
    end;
end;
$$;

-- ============================================================
-- 3. RPC：用户档案 / 搭档绑定
-- ============================================================

-- 登录后确保当前用户存在档案（首次登录自动生成唯一邀请码）
create or replace function public.ensure_user_profile(p_nickname text default '新用户')
returns public.users
language plpgsql
security definer
set search_path = public
as $$
declare
    v_user public.users;
    v_uid uuid := auth.uid();
    v_code text;
begin
    if v_uid is null then
        raise exception 'unauthenticated';
    end if;

    select * into v_user from public.users where id = v_uid;
    if found then
        return v_user;
    end if;

    loop
        v_code := 'SNACK-' || upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 4));
        begin
            insert into public.users (id, nickname, invite_code)
            values (v_uid, coalesce(nullif(trim(p_nickname), ''), '新用户'), v_code)
            returning * into v_user;
            exit;
        exception when unique_violation then
            -- 邀请码碰撞则重试
        end;
    end loop;

    return v_user;
end;
$$;

-- 通过邀请码绑定搭档（双向写入 partner_id 与确定性 pair_key）
create or replace function public.bind_partner(p_invite_code text)
returns public.users
language plpgsql
security definer
set search_path = public
as $$
declare
    v_me public.users;
    v_partner public.users;
    v_key text;
begin
    if auth.uid() is null then
        raise exception 'unauthenticated';
    end if;

    select * into v_me from public.users where id = auth.uid() for update;
    if not found then
        raise exception 'profile_not_found';
    end if;
    if v_me.partner_id is not null then
        raise exception 'already_bound';
    end if;

    select * into v_partner from public.users
    where invite_code = upper(trim(p_invite_code)) and id <> auth.uid()
    for update;
    if not found then
        raise exception 'invalid_invite_code';
    end if;
    if v_partner.partner_id is not null then
        raise exception 'partner_already_bound';
    end if;

    v_key := least(v_me.id::text, v_partner.id::text) || '_' || greatest(v_me.id::text, v_partner.id::text);

    update public.users set partner_id = v_partner.id, pair_key = v_key where id = v_me.id;
    update public.users set partner_id = v_me.id, pair_key = v_key where id = v_partner.id;

    select * into v_me from public.users where id = auth.uid();
    return v_me;
end;
$$;

-- 解除绑定（双方同时清空）
create or replace function public.unbind_partner()
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_me public.users;
begin
    if auth.uid() is null then
        raise exception 'unauthenticated';
    end if;

    select * into v_me from public.users where id = auth.uid() for update;
    if not found then
        return;
    end if;

    update public.users
    set partner_id = null, pair_key = null
    where id = v_me.id or id = v_me.partner_id;
end;
$$;

-- ============================================================
-- 4. RPC：配额配置与原子打卡 / 撤回
-- ============================================================

-- 更新配额配置（不存在则创建当月记录）；参数为空时保留默认/原值
create or replace function public.set_quota_config(
    p_pair_key text,
    p_month_key text,
    p_total_quota int default null,
    p_warn_threshold double precision default null,
    p_night_reminder_enabled boolean default null
) returns public.quotas
language plpgsql
security definer
set search_path = public
as $$
declare
    v_quota public.quotas;
begin
    if not exists (
        select 1 from public.users where id = auth.uid() and pair_key = p_pair_key
    ) then
        raise exception 'forbidden';
    end if;

    insert into public.quotas (pair_key, month_key, total_quota, warn_threshold, night_reminder_enabled)
    values (
        p_pair_key,
        p_month_key,
        coalesce(p_total_quota, 4),
        coalesce(p_warn_threshold, 0.80),
        coalesce(p_night_reminder_enabled, true)
    )
    on conflict (pair_key, month_key) do update
        set total_quota = coalesce(p_total_quota, public.quotas.total_quota),
            warn_threshold = coalesce(p_warn_threshold, public.quotas.warn_threshold),
            night_reminder_enabled = coalesce(p_night_reminder_enabled, public.quotas.night_reminder_enabled),
            updated_at = now()
    returning * into v_quota;

    return v_quota;
end;
$$;

-- 原子打卡：校验调用者属于该 pair_key，额度 +1 并写入打卡记录
create or replace function public.check_in_snack(
    p_pair_key text,
    p_month_key text,
    p_note text
) returns public.snack_logs
language plpgsql
security definer
set search_path = public
as $$
declare
    v_me public.users;
    v_log public.snack_logs;
begin
    select * into v_me from public.users
    where id = auth.uid() and pair_key = p_pair_key;
    if not found then
        raise exception 'forbidden';
    end if;

    insert into public.quotas (pair_key, month_key)
    values (p_pair_key, p_month_key)
    on conflict (pair_key, month_key) do nothing;

    update public.quotas
    set used_count = used_count + 1, updated_at = now()
    where pair_key = p_pair_key and month_key = p_month_key;

    insert into public.snack_logs (pair_key, user_id, author_name, note, month_key)
    values (
        p_pair_key,
        auth.uid(),
        v_me.nickname,
        coalesce(nullif(trim(p_note), ''), '夜宵打卡'),
        p_month_key
    )
    returning * into v_log;

    return v_log;
end;
$$;

-- 原子撤回：仅本人、10 分钟内、未撤回的记录可撤回，同时恢复额度
create or replace function public.undo_snack_log(p_log_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
    v_log public.snack_logs;
begin
    select * into v_log from public.snack_logs
    where id = p_log_id
      and user_id = auth.uid()
      and is_undone = false
      and created_at > now() - interval '10 minutes'
    for update;

    if not found then
        return false;
    end if;

    update public.snack_logs set is_undone = true where id = p_log_id;
    update public.quotas
    set used_count = greatest(0, used_count - 1), updated_at = now()
    where pair_key = v_log.pair_key and month_key = v_log.month_key;

    return true;
end;
$$;

-- 注销当前账号：先解除搭档绑定并清理共享配额，再删除 auth.users（级联删除档案、打卡与体重记录）
create or replace function public.delete_my_account()
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_partner uuid;
    v_pair_key text;
begin
    if v_uid is null then
        raise exception 'unauthenticated';
    end if;

    select partner_id, pair_key into v_partner, v_pair_key from public.users where id = v_uid;
    if v_partner is not null then
        update public.users set partner_id = null, pair_key = null where id = v_partner;
    end if;
    if v_pair_key is not null then
        delete from public.quotas where pair_key = v_pair_key;
    end if;

    delete from auth.users where id = v_uid;
end;
$$;

revoke all on function public.delete_my_account() from public;
grant execute on function public.delete_my_account() to authenticated;

-- 仅允许已登录用户调用 RPC
revoke all on function public.ensure_user_profile(text) from public;
revoke all on function public.bind_partner(text) from public;
revoke all on function public.unbind_partner() from public;
revoke all on function public.set_quota_config(text, text, int, double precision, boolean) from public;
revoke all on function public.check_in_snack(text, text, text) from public;
revoke all on function public.undo_snack_log(uuid) from public;

grant execute on function public.ensure_user_profile(text) to authenticated;
grant execute on function public.bind_partner(text) to authenticated;
grant execute on function public.unbind_partner() to authenticated;
grant execute on function public.set_quota_config(text, text, int, double precision, boolean) to authenticated;
grant execute on function public.check_in_snack(text, text, text) to authenticated;
grant execute on function public.undo_snack_log(uuid) to authenticated;
