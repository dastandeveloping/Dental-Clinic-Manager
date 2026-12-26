-- DentalClinics invitation links, requests, and scoped approval controls.
create table if not exists public.clinic_invitations (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  role text not null default 'DENTIST' check (role = 'DENTIST'),
  email text null,
  full_name text not null default '',
  phone text not null default '',
  specialty text not null default '',
  token_hash text not null unique,
  expires_at timestamptz not null,
  redeemed_at timestamptz null,
  redeemed_by uuid null references auth.users(id) on delete set null,
  revoked_at timestamptz null,
  created_by uuid not null references auth.users(id),
  created_at timestamptz not null default now(),
  constraint clinic_invitations_email_check check (email is null or (length(email) <= 254 and position('@' in email) > 1)),
  constraint clinic_invitations_name_check check (length(full_name) <= 160),
  constraint clinic_invitations_phone_check check (length(phone) <= 40),
  constraint clinic_invitations_specialty_check check (length(specialty) <= 120)
);
create index if not exists clinic_invitations_clinic_created_idx on public.clinic_invitations (clinic_id, created_at desc);
create index if not exists clinic_invitations_open_expiry_idx on public.clinic_invitations (expires_at) where redeemed_at is null and revoked_at is null;

create table if not exists public.clinic_join_requests (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  invitation_id uuid not null unique references public.clinic_invitations(id),
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null default 'DENTIST' check (role = 'DENTIST'),
  full_name text not null,
  email text not null,
  phone text not null default '',
  specialty text not null default '',
  status text not null default 'PENDING' check (status in ('PENDING','APPROVED','REJECTED')),
  decision_note text not null default '',
  created_by uuid not null references auth.users(id),
  reviewed_by uuid null references auth.users(id),
  reviewed_at timestamptz null,
  created_at timestamptz not null default now(),
  constraint clinic_join_requests_name_check check (length(trim(full_name)) between 1 and 160),
  constraint clinic_join_requests_email_check check (length(email) <= 254 and position('@' in email) > 1),
  constraint clinic_join_requests_phone_check check (length(phone) <= 40),
  constraint clinic_join_requests_specialty_check check (length(specialty) <= 120)
);
create index if not exists clinic_join_requests_clinic_status_idx on public.clinic_join_requests (clinic_id, status, created_at desc);
create unique index if not exists clinic_join_requests_one_pending_user_idx on public.clinic_join_requests (clinic_id, user_id) where status = 'PENDING';

alter table public.clinic_invitations enable row level security;
alter table public.clinic_join_requests enable row level security;
drop policy if exists clinic_invitations_manager_read on public.clinic_invitations;
create policy clinic_invitations_manager_read on public.clinic_invitations for select to authenticated using (public.is_app_owner() or public.is_clinic_manager(clinic_id));
drop policy if exists clinic_join_requests_manager_read on public.clinic_join_requests;
create policy clinic_join_requests_manager_read on public.clinic_join_requests for select to authenticated using (public.is_app_owner() or public.is_clinic_manager(clinic_id));
revoke all on table public.clinic_invitations from anon, authenticated;
revoke all on table public.clinic_join_requests from anon, authenticated;
grant select on table public.clinic_invitations to authenticated;
grant select on table public.clinic_join_requests to authenticated;
grant all on table public.clinic_invitations to service_role;
grant all on table public.clinic_join_requests to service_role;

create or replace function public.redeem_clinic_invitation(p_token_hash text,p_user_id uuid,p_email text,p_full_name text,p_phone text default '',p_specialty text default '')
returns jsonb language plpgsql security definer set search_path = '' as $function$
declare v_invitation public.clinic_invitations%rowtype; v_request_id uuid; v_email text := lower(trim(coalesce(p_email,''))); v_name text := trim(coalesce(p_full_name,''));
begin
  if p_token_hash is null or length(p_token_hash) <> 64 or p_user_id is null or v_email = '' or position('@' in v_email) < 2 or v_name = '' or length(v_name) > 160 or length(coalesce(p_phone,'')) > 40 or length(coalesce(p_specialty,'')) > 120 then
    return jsonb_build_object('ok',false,'error','Invalid registration details');
  end if;
  select * into v_invitation from public.clinic_invitations where token_hash=p_token_hash for update;
  if not found then return jsonb_build_object('ok',false,'error','Invitation is invalid or has already been used'); end if;
  if v_invitation.revoked_at is not null then return jsonb_build_object('ok',false,'error','This invitation has been revoked'); end if;
  if v_invitation.redeemed_at is not null then return jsonb_build_object('ok',false,'error','This invitation has already been used'); end if;
  if v_invitation.expires_at <= now() then return jsonb_build_object('ok',false,'error','This invitation has expired'); end if;
  if v_invitation.email is not null and v_invitation.email <> v_email then return jsonb_build_object('ok',false,'error','This invitation was issued for a different email address'); end if;
  if exists(select 1 from public.clinic_memberships cm where cm.clinic_id=v_invitation.clinic_id and cm.user_id=p_user_id) then return jsonb_build_object('ok',false,'error','This account already has a membership in the clinic'); end if;
  if exists(select 1 from public.clinic_join_requests jr where jr.clinic_id=v_invitation.clinic_id and jr.user_id=p_user_id and jr.status='PENDING') then return jsonb_build_object('ok',false,'error','A join request is already pending for this account'); end if;
  update public.clinic_invitations set redeemed_at=now(),redeemed_by=p_user_id where id=v_invitation.id and redeemed_at is null and revoked_at is null;
  if not found then return jsonb_build_object('ok',false,'error','Invitation has already been used'); end if;
  insert into public.clinic_join_requests(clinic_id,invitation_id,user_id,role,full_name,email,phone,specialty,status,created_by)
  values(v_invitation.clinic_id,v_invitation.id,p_user_id,'DENTIST',v_name,v_email,trim(coalesce(p_phone,'')),trim(coalesce(p_specialty,'')),'PENDING',v_invitation.created_by)
  returning id into v_request_id;
  return jsonb_build_object('ok',true,'request_id',v_request_id,'clinic_id',v_invitation.clinic_id,'status','PENDING');
end; $function$;
revoke all on function public.redeem_clinic_invitation(text,uuid,text,text,text,text) from public,anon,authenticated;
grant execute on function public.redeem_clinic_invitation(text,uuid,text,text,text,text) to service_role;

create or replace function public.revoke_clinic_invitation(p_invitation_id uuid)
returns void language plpgsql security definer set search_path = '' as $function$
declare v_clinic_id uuid;
begin
  select clinic_id into v_clinic_id from public.clinic_invitations where id=p_invitation_id for update;
  if not found then raise exception 'Invitation not found'; end if;
  if not (public.is_app_owner() or public.is_clinic_manager(v_clinic_id)) then raise exception 'Only the application owner or clinic Manager can revoke invitations'; end if;
  update public.clinic_invitations set revoked_at=now() where id=p_invitation_id and redeemed_at is null and revoked_at is null;
  if not found then raise exception 'Invitation is already used, revoked, or unavailable'; end if;
end; $function$;
revoke all on function public.revoke_clinic_invitation(uuid) from public,anon;
grant execute on function public.revoke_clinic_invitation(uuid) to authenticated;

create or replace function public.review_clinic_join_request(p_request_id uuid,p_approve boolean,p_decision_note text default '')
returns void language plpgsql security definer set search_path = '' as $function$
declare v_request public.clinic_join_requests%rowtype; v_membership_id uuid;
begin
  select * into v_request from public.clinic_join_requests where id=p_request_id for update;
  if not found then raise exception 'Join request not found'; end if;
  if not (public.is_app_owner() or public.is_clinic_manager(v_request.clinic_id)) then raise exception 'Only the application owner or clinic Manager can review join requests'; end if;
  if v_request.status <> 'PENDING' then raise exception 'This join request has already been reviewed'; end if;
  if coalesce(p_approve,false) then
    select id into v_membership_id from public.clinic_memberships where clinic_id=v_request.clinic_id and user_id=v_request.user_id limit 1 for update;
    if v_membership_id is null then
      insert into public.clinic_memberships(clinic_id,user_id,role,full_name,email,phone,specialty,active,created_by)
      values(v_request.clinic_id,v_request.user_id,'DENTIST',v_request.full_name,v_request.email,v_request.phone,v_request.specialty,true,v_request.created_by);
    else
      update public.clinic_memberships set role='DENTIST',full_name=v_request.full_name,email=v_request.email,phone=v_request.phone,specialty=v_request.specialty,active=true where id=v_membership_id;
    end if;
  end if;
  update public.clinic_join_requests set status=case when p_approve then 'APPROVED' else 'REJECTED' end,decision_note=left(coalesce(p_decision_note,''),500),reviewed_by=auth.uid(),reviewed_at=now() where id=p_request_id;
end; $function$;
revoke all on function public.review_clinic_join_request(uuid,boolean,text) from public,anon;
grant execute on function public.review_clinic_join_request(uuid,boolean,text) to authenticated;

create or replace function public.set_clinic_member_active_scoped(p_membership_id uuid,p_active boolean)
returns void language plpgsql security definer set search_path = '' as $function$
declare v_clinic_id uuid; v_role text;
begin
  select clinic_id,role into v_clinic_id,v_role from public.clinic_memberships where id=p_membership_id for update;
  if not found then raise exception 'Membership not found'; end if;
  if not (public.is_app_owner() or public.is_clinic_manager(v_clinic_id)) then raise exception 'Only the application owner or clinic Manager can change membership status'; end if;
  if v_role='MANAGER' and not public.is_app_owner() then raise exception 'Only the application owner can change a Manager account'; end if;
  if v_role='MANAGER' and not p_active and not exists(select 1 from public.clinic_memberships cm where cm.clinic_id=v_clinic_id and cm.role='MANAGER' and cm.active=true and cm.id<>p_membership_id) then raise exception 'A clinic must retain at least one active Manager'; end if;
  update public.clinic_memberships set active=p_active where id=p_membership_id;
end; $function$;
revoke all on function public.set_clinic_member_active_scoped(uuid,boolean) from public,anon;
grant execute on function public.set_clinic_member_active_scoped(uuid,boolean) to authenticated;
