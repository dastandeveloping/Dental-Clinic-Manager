create table if not exists public.clinic_device_bindings (
  user_id uuid primary key references auth.users(id) on delete cascade,
  device_id text not null check (device_id ~ '^[a-f0-9]{64}$'),
  device_label text not null default '',
  bound_at timestamptz not null default now(),
  pending_device_id text check (pending_device_id is null or pending_device_id ~ '^[a-f0-9]{64}$'),
  pending_device_label text not null default '',
  pending_requested_at timestamptz,
  transfer_approved_by uuid references auth.users(id),
  transfer_approved_at timestamptz,
  updated_at timestamptz not null default now()
);

alter table public.clinic_device_bindings enable row level security;
revoke all on table public.clinic_device_bindings from anon, authenticated;
grant all on table public.clinic_device_bindings to service_role;

create or replace function public.redeem_clinic_invitation_with_device(
  p_token_hash text,
  p_user_id uuid,
  p_email text,
  p_full_name text,
  p_phone text default '',
  p_specialty text default '',
  p_device_id text default '',
  p_device_label text default ''
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_invitation public.clinic_invitations%rowtype;
  v_request_id uuid;
  v_email text := lower(trim(coalesce(p_email, '')));
  v_name text := trim(coalesce(p_full_name, ''));
  v_device_id text := lower(trim(coalesce(p_device_id, '')));
begin
  if p_token_hash is null or length(p_token_hash) <> 64 or p_user_id is null
     or v_email = '' or position('@' in v_email) < 2
     or v_name = '' or length(v_name) > 160
     or length(coalesce(p_phone, '')) > 40
     or length(coalesce(p_specialty, '')) > 120
     or v_device_id !~ '^[a-f0-9]{64}$'
     or length(coalesce(p_device_label, '')) > 120 then
    return jsonb_build_object('ok', false, 'error', 'Invalid registration or device details');
  end if;

  if exists (select 1 from public.clinic_device_bindings b where b.user_id = p_user_id) then
    return jsonb_build_object('ok', false, 'error', 'This account already has a registered device');
  end if;

  select * into v_invitation
    from public.clinic_invitations
   where token_hash = p_token_hash
   for update;

  if not found then
    return jsonb_build_object('ok', false, 'error', 'Invitation is invalid or has already been used');
  end if;
  if v_invitation.revoked_at is not null then
    return jsonb_build_object('ok', false, 'error', 'This invitation has been revoked');
  end if;
  if v_invitation.redeemed_at is not null then
    return jsonb_build_object('ok', false, 'error', 'This invitation has already been used');
  end if;
  if v_invitation.expires_at <= now() then
    return jsonb_build_object('ok', false, 'error', 'This invitation has expired');
  end if;
  if v_invitation.email is not null and v_invitation.email <> v_email then
    return jsonb_build_object('ok', false, 'error', 'This invitation was issued for a different email address');
  end if;
  if exists (
    select 1 from public.clinic_memberships cm
     where cm.clinic_id = v_invitation.clinic_id and cm.user_id = p_user_id
  ) then
    return jsonb_build_object('ok', false, 'error', 'This account already has a membership in the clinic');
  end if;
  if exists (
    select 1 from public.clinic_join_requests jr
     where jr.clinic_id = v_invitation.clinic_id
       and jr.user_id = p_user_id
       and jr.status = 'PENDING'
  ) then
    return jsonb_build_object('ok', false, 'error', 'A join request is already pending for this account');
  end if;

  update public.clinic_invitations
     set redeemed_at = now(), redeemed_by = p_user_id
   where id = v_invitation.id and redeemed_at is null and revoked_at is null;
  if not found then
    return jsonb_build_object('ok', false, 'error', 'Invitation has already been used');
  end if;

  insert into public.clinic_join_requests (
    clinic_id, invitation_id, user_id, role, full_name, email, phone, specialty, status, created_by
  ) values (
    v_invitation.clinic_id, v_invitation.id, p_user_id, 'DENTIST',
    v_name, v_email, trim(coalesce(p_phone, '')), trim(coalesce(p_specialty, '')),
    'PENDING', v_invitation.created_by
  ) returning id into v_request_id;

  insert into public.clinic_device_bindings(user_id, device_id, device_label)
  values (p_user_id, v_device_id, left(trim(coalesce(p_device_label, '')), 120));

  return jsonb_build_object(
    'ok', true, 'request_id', v_request_id,
    'clinic_id', v_invitation.clinic_id, 'status', 'PENDING', 'device_bound', true
  );
end;
$function$;

revoke all on function public.redeem_clinic_invitation_with_device(text, uuid, text, text, text, text, text, text)
  from public, anon, authenticated;
grant execute on function public.redeem_clinic_invitation_with_device(text, uuid, text, text, text, text, text, text)
  to service_role;
