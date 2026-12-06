package com.example.core

object SupabaseSqlTemplate {
    const val SCHEMA_SQL = """-- Run in Supabase SQL Editor to fix "Email not confirmed" & create Admin
update auth.users
set email_confirmed_at = coalesce(email_confirmed_at, now())
where email_confirmed_at is null;

-- See /supabase/schema.sql in the project root for the full schema, auto-confirm trigger, RLS policies, and administrator provisioning."""
}
