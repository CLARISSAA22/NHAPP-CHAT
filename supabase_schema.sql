-- Run this script in your Supabase SQL Editor

-- 1. Create Users Table (extends auth.users)
create table public.users (
  id uuid references auth.users on delete cascade not null primary key,
  name text not null,
  avatar_url text,
  created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- Turn on RLS for public.users
alter table public.users enable row level security;
create policy "Users can view all users." on public.users for select using (true);
create policy "Users can insert their own profile." on public.users for insert with check (auth.uid() = id);
create policy "Users can update own profile." on public.users for update using (auth.uid() = id);

-- 2. Create Chats Table
create table public.chats (
  id uuid default uuid_generate_v4() primary key,
  created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

alter table public.chats enable row level security;
create policy "Users can view chats they are part of." on public.chats for select using (
  exists (select 1 from public.chat_participants where chat_id = id and user_id = auth.uid())
);
create policy "Users can create chats." on public.chats for insert with check (auth.role() = 'authenticated');

-- 3. Create Chat Participants Table (Many-to-Many relationship between Users and Chats)
create table public.chat_participants (
  chat_id uuid references public.chats on delete cascade not null,
  user_id uuid references public.users on delete cascade not null,
  joined_at timestamp with time zone default timezone('utc'::text, now()) not null,
  primary key (chat_id, user_id)
);

alter table public.chat_participants enable row level security;
create policy "Users can view participants of their chats." on public.chat_participants for select using (
  exists (select 1 from public.chat_participants where chat_id = chat_participants.chat_id and user_id = auth.uid())
);
create policy "Users can insert participants." on public.chat_participants for insert with check (auth.role() = 'authenticated');

-- 4. Create Messages Table
create table public.messages (
  id uuid default uuid_generate_v4() primary key,
  chat_id uuid references public.chats on delete cascade not null,
  sender_id uuid references public.users on delete cascade not null,
  content text not null,
  created_at timestamp with time zone default timezone('utc'::text, now()) not null,
  read_at timestamp with time zone
);

alter table public.messages enable row level security;
create policy "Users can view messages in their chats." on public.messages for select using (
  exists (select 1 from public.chat_participants where chat_id = messages.chat_id and user_id = auth.uid())
);
create policy "Users can send messages to their chats." on public.messages for insert with check (
  sender_id = auth.uid() and exists (select 1 from public.chat_participants where chat_id = messages.chat_id and user_id = auth.uid())
);

-- Turn on Realtime for these tables
alter publication supabase_realtime add table public.chats;
alter publication supabase_realtime add table public.chat_participants;
alter publication supabase_realtime add table public.messages;
alter publication supabase_realtime add table public.users;

-- Trigger to create a user profile when a new auth user signs up
create or replace function public.handle_new_user()
returns trigger as $$
begin
  insert into public.users (id, name)
  values (new.id, split_part(new.email, '@', 1));
  return new;
end;
$$ language plpgsql security definer;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute procedure public.handle_new_user();
