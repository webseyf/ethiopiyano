<?php

namespace Tests\Feature;

use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Tests\TestCase;

class SyncApiTest extends TestCase
{
    use RefreshDatabase;

    public function test_auth_and_sync_and_user_isolation(): void
    {
        $regA = $this->postJson('/api/register', [
            'name' => 'Researcher A',
            'email' => 'a@example.com',
            'password' => 'secret123',
        ]);
        $regA->assertStatus(201);
        $tokenA = $regA->json('token');

        $regB = $this->postJson('/api/register', [
            'name' => 'Researcher B',
            'email' => 'b@example.com',
            'password' => 'secret123',
        ]);
        $regB->assertStatus(201);
        $tokenB = $regB->json('token');

        $folderId = (string) Str::uuid();
        $docId = (string) Str::uuid();
        $tagId = (string) Str::uuid();
        $now = 1700000000000;

        $syncA = $this->withToken($tokenA)->postJson('/api/sync', [
            'last_sync_at_ms' => 0,
            'device_id' => 'device-1',
            'folders' => [[
                'id' => $folderId,
                'parent_id' => null,
                'name' => 'Comparative Religion',
                'sort_order' => 0,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
            ]],
            'tags' => [[
                'id' => $tagId,
                'name' => 'Trinity',
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
            ]],
            'documents' => [[
                'id' => $docId,
                'folder_id' => $folderId,
                'title' => 'Jesus and the Father',
                'content_json' => '[]',
                'plain_text' => 'Personal analysis',
                'document_type' => 'RESEARCH',
                'is_favorite' => true,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
                'tag_ids' => [$tagId],
            ]],
        ]);

        $syncA->assertStatus(200);
        $this->assertCount(1, $syncA->json('folders'));
        $this->assertCount(1, $syncA->json('documents'));

        // User B should see 0 items from User A
        $syncB = $this->withToken($tokenB)->postJson('/api/sync', [
            'last_sync_at_ms' => 0,
            'device_id' => 'device-2',
        ]);
        $syncB->assertStatus(200);
        $this->assertCount(0, $syncB->json('folders'));
        $this->assertCount(0, $syncB->json('documents'));

        // Attachment upload & user isolation
        Storage::fake('local');
        $attId = (string) Str::uuid();
        $upload = $this->withToken($tokenA)->post('/api/attachments/upload', [
            'id' => $attId,
            'file' => UploadedFile::fake()->create('evidence.pdf', 120, 'application/pdf'),
        ]);
        $upload->assertStatus(200);

        $this->withToken($tokenA)->get("/api/attachments/{$attId}/download")->assertStatus(200);
        $this->withToken($tokenB)->get("/api/attachments/{$attId}/download")->assertStatus(404);
    }
}

