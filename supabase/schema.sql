-- SnackPact（夜宵契约）Supabase PostgreSQL 完整建表与 RLS 安全策略
-- 可直接在 Supabase Dashboard -> SQL Editor 中执行

create extension if not exists "pgcrypto";

-- 1. 用户表
create table if not exists public.users (
    id uuid primary key references auth.users(id) on delete cascade,
    nickname text not null default '新用户',
    invite_code text unique not null,
    partner_id uuid references public.users(id) on delete set null,
    pair_key text, -- 排序后的 "<min_uuid>_<max_uuid>"，用于双人共享配额主键
    created_at timestamptz not null default now()
);

-- 2. 月度共享配额表
create table if not exists public.quotas (
    id uuid primary key default gen_random_uuid(),
    pair_key text not null,
    month_key text not null, -- 例如 '2026-12'
    total_quota int not null default 4 check (total_quota between 1 and 30),
    used_count int not null default 0 check (used_count >= 0),
    warn_threshold double precision not null default 0.80,
    updated_at timestamptz not null default now(),
    unique(pair_key, month_key)
);

-- 3. 夜宵打卡记录表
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

-- 4. 体重追踪日志表
create table if not exists public.weight_logs (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.users(id) on delete cascade,
    weight_kg double precision not null check (weight_kg between 20 and 250),
    recorded_date date not null default current_date,
    note text not null default '',
    created_at timestamptz not null default now()
);

-- 启用 RLS 行级安全策略
alter table public.users enable row level security;
alter table public.quotas enable row level security;
alter table public.snack_logs enable row level security;
alter table public.weight_logs enable row level security;

create policy "users_read_self_or_partner" on public.users
    for select using (id = auth.uid() or partner_id = auth.uid());

create policy "users_update_self" on public.users
    for update using (id = auth.uid());

create policy "quotas_read_pair" on public.quotas
    for select using (
        pair_key in (select pair_key from public.users where id = auth.uid())
    );

create policy "snack_logs_read_pair" on public.snack_logs
    for select using (
        pair_key in (select pair_key from public.users where id = auth.uid())
    );

create policy "weight_logs_manage_self" on public.weight_logs
    for all using (user_id = auth.uid()) with check (user_id = auth.uid());

-- 开启 Realtime 实时订阅
alter publication supabase_realtime add table public.quotas;
alter publication supabase_realtime add table public.snack_logs;

-- 原子打卡 RPC（避免并发超写）
create or replace function public.check_in_snack(
    p_pair_key text,
    p_month_key text,
    p_note text,
    p_author_name text
) returns public.snack_logs
language plpgsql
security definer
as $$
declare
    v_log public.snack_logs;
begin
    insert into public.quotas (pair_key, month_key)
    values (p_pair_key, p_month_key)
    on conflict (pair_key, month_key) do nothing;

    update public.quotas
    set used_count = used_count + 1, updated_at = now()
    where pair_key = p_pair_key and month_key = p_month_key;

    insert into public.snack_logs (pair_key, user_id, author_name, note, month_key)
    values (p_pair_key, auth.uid(), p_author_name, coalesce(nullif(p_note, ''), '夜宵打卡'), p_month_key)
    returning * into v_log;

    return v_log;
end;
$$;

-- 原子撤回 RPC
create or replace function public.undo_snack_log(p_log_id uuid)
returns boolean
language plpgsql
security definer
as $$
declare
    v_log public.snack_logs;
begin
    select * into v_log from public.snack_logs
    where id = p_log_id and user_id = auth.uid() and is_undone = false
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
