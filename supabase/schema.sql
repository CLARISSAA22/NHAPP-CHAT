-- 1. Enable UUID extension
create extension if not exists "uuid-ossp";

-- 2. USERS Table (Links to Supabase Auth)
create table public.users (
  id uuid references auth.users on delete cascade primary key,
  name text not null,
  avatar_url text,
  created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 3. CHATS Table (1:1 chat container)
create table public.chats (
  id uuid primary key default uuid_generate_v4(),
  created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 4. CHAT_MEMBERS Table (Links users <-> chats)
create table public.chat_members (
  chat_id uuid references public.chats(id) on delete cascade not null,
  user_id uuid references public.users(id) on delete cascade not null,
  primary key (chat_id, user_id)
);

-- 5. MESSAGES Table
create table public.messages (
  id uuid primary key default uuid_generate_v4(),
  chat_id uuid references public.chats(id) on delete cascade not null,
  sender_id uuid references public.users(id) on delete cascade not null,
  content text not null,
  created_at timestamp with time zone default timezone('utc'::text, now()) not null,
  read_at timestamp with time zone
);

-- 6. Important Indexes (Required)
create index if not exists chat_members_user_id_idx on public.chat_members(user_id);
create index if not exists messages_chat_id_created_at_idx on public.messages(chat_id, created_at desc);

-- 7. Enable Realtime triggers
drop publication if exists supabase_realtime;
create publication supabase_realtime;
alter publication supabase_realtime add table public.messages;
alter publication supabase_realtime add table public.users;
alter publication supabase_realtime add table public.chats;

-- 8. Row Level Security (RLS) Setup
alter table public.users enable row level security;
alter table public.chats enable row level security;
alter table public.chat_members enable row level security;
alter table public.messages enable row level security;

-- Policies for Users
create policy "Users can view all users" on public.users for select using (true);
create policy "Users update own profile" on public.users for update using (auth.uid() = id);

-- Policies for Chat Members
create policy "Users view own chat memberships" on public.chat_members for select using (auth.uid() = user_id);
create policy "Users insert own memberships" on public.chat_members for insert with check (auth.uid() = user_id);

-- Policies for Chats
create policy "Users view chats they belong to" on public.chats for select using (
  exists (select 1 from public.chat_members where chat_id = chats.id and user_id = auth.uid())
);
create policy "Authenticated users create chats" on public.chats for insert to authenticated with check (true);

-- Policies for Messages
create policy "Users view messages of their chats" on public.messages for select using (
  exists (select 1 from public.chat_members where chat_id = messages.chat_id and user_id = auth.uid())
);
create policy "Users send messages to their chats" on public.messages for insert with check (
  exists (select 1 from public.chat_members where chat_id = messages.chat_id and user_id = auth.uid())
  and auth.uid() = sender_id
);

-- 9. Trigger to create user profile on signup
drop trigger if exists on_auth_user_created on auth.users;
drop function if exists public.handle_new_user();

create or replace function public.handle_new_user()
returns trigger as $$
begin
  insert into public.users (id, name, avatar_url)
  values (new.id, coalesce(new.raw_user_meta_data->>'name', 'User'), new.raw_user_meta_data->>'avatar_url');
  return new;
end;
$$ language plpgsql security definer;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute procedure public.handle_new_user();
