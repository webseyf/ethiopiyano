<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Attachment;
use App\Models\Document;
use App\Models\Folder;
use App\Models\InboxItem;
use App\Models\Tag;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class SyncController extends Controller
{
    public function sync(Request $request): JsonResponse
    {
        $user = $request->user();
        $lastSyncAtMs = (int) $request->input('last_sync_at_ms', 0);
        $serverTimeMs = (int) round(microtime(true) * 1000);
        $conflicts = [];

        DB::transaction(function () use ($request, $user, $lastSyncAtMs, &$conflicts) {
            // 1. Folders
            foreach ($request->input('folders', []) as $item) {
                $existing = Folder::where('id', $item['id'])->where('user_id', $user->id)->first();
                if (!$existing || (int) $item['updated_at_ms'] >= (int) $existing->updated_at_ms) {
                    Folder::updateOrCreate(
                        ['id' => $item['id'], 'user_id' => $user->id],
                        [
                            'parent_id' => $item['parent_id'] ?? null,
                            'name' => $item['name'],
                            'sort_order' => $item['sort_order'] ?? 0,
                            'created_at_ms' => $item['created_at_ms'],
                            'updated_at_ms' => $item['updated_at_ms'],
                            'deleted_at_ms' => $item['deleted_at_ms'] ?? null,
                        ]
                    );
                }
            }

            // 2. Tags
            foreach ($request->input('tags', []) as $item) {
                $existing = Tag::where('id', $item['id'])->where('user_id', $user->id)->first();
                if (!$existing || (int) $item['updated_at_ms'] >= (int) $existing->updated_at_ms) {
                    Tag::updateOrCreate(
                        ['id' => $item['id'], 'user_id' => $user->id],
                        [
                            'name' => $item['name'],
                            'created_at_ms' => $item['created_at_ms'],
                            'updated_at_ms' => $item['updated_at_ms'],
                            'deleted_at_ms' => $item['deleted_at_ms'] ?? null,
                        ]
                    );
                }
            }

            // 3. Documents (with conflict detection)
            foreach ($request->input('documents', []) as $item) {
                $existing = Document::where('id', $item['id'])->where('user_id', $user->id)->with('tags')->first();
                if ($existing && $lastSyncAtMs > 0 && (int) $existing->updated_at_ms > $lastSyncAtMs && (int) $existing->updated_at_ms > (int) $item['updated_at_ms']) {
                    $conflicts[] = [
                        'document_id' => $existing->id,
                        'server_document' => $this->formatDocument($existing),
                    ];
                    continue;
                }

                $doc = Document::updateOrCreate(
                    ['id' => $item['id'], 'user_id' => $user->id],
                    [
                        'folder_id' => $item['folder_id'] ?? null,
                        'title' => $item['title'] ?? '',
                        'content_json' => $item['content_json'] ?? '[]',
                        'plain_text' => $item['plain_text'] ?? '',
                        'document_type' => $item['document_type'] ?? 'RESEARCH',
                        'question_category' => $item['question_category'] ?? null,
                        'is_favorite' => (bool) ($item['is_favorite'] ?? false),
                        'last_opened_at_ms' => $item['last_opened_at_ms'] ?? null,
                        'created_at_ms' => $item['created_at_ms'],
                        'updated_at_ms' => $item['updated_at_ms'],
                        'deleted_at_ms' => $item['deleted_at_ms'] ?? null,
                    ]
                );

                if (isset($item['tag_ids']) && is_array($item['tag_ids'])) {
                    $validTagIds = Tag::where('user_id', $user->id)
                        ->whereIn('id', $item['tag_ids'])
                        ->pluck('id')
                        ->all();
                    $doc->tags()->sync($validTagIds);
                }
            }

            // 4. Attachments metadata
            foreach ($request->input('attachments', []) as $item) {
                $existing = Attachment::where('id', $item['id'])->where('user_id', $user->id)->first();
                Attachment::updateOrCreate(
                    ['id' => $item['id'], 'user_id' => $user->id],
                    [
                        'document_id' => $item['document_id'] ?? null,
                        'inbox_item_id' => $item['inbox_item_id'] ?? null,
                        'file_name' => $item['file_name'],
                        'mime_type' => $item['mime_type'],
                        'file_size' => $item['file_size'] ?? 0,
                        'remote_path' => $item['remote_path'] ?? $existing?->remote_path,
                        'is_inline_image' => (bool) ($item['is_inline_image'] ?? false),
                        'caption' => $item['caption'] ?? null,
                        'created_at_ms' => $item['created_at_ms'],
                        'updated_at_ms' => $item['updated_at_ms'],
                        'deleted_at_ms' => $item['deleted_at_ms'] ?? null,
                    ]
                );
            }

            // 5. Inbox items
            foreach ($request->input('inbox_items', []) as $item) {
                $existing = InboxItem::where('id', $item['id'])->where('user_id', $user->id)->first();
                if (!$existing || (int) $item['updated_at_ms'] >= (int) $existing->updated_at_ms) {
                    InboxItem::updateOrCreate(
                        ['id' => $item['id'], 'user_id' => $user->id],
                        [
                            'title' => $item['title'],
                            'content' => $item['content'] ?? '',
                            'converted_document_id' => $item['converted_document_id'] ?? null,
                            'created_at_ms' => $item['created_at_ms'],
                            'updated_at_ms' => $item['updated_at_ms'],
                            'deleted_at_ms' => $item['deleted_at_ms'] ?? null,
                        ]
                    );
                }
            }
        });

        // Pull changes updated since lastSyncAtMs
        $folders = Folder::where('user_id', $user->id)
            ->where('updated_at_ms', '>', $lastSyncAtMs)
            ->get()
            ->map(fn (Folder $f) => [
                'id' => $f->id,
                'parent_id' => $f->parent_id,
                'name' => $f->name,
                'sort_order' => (int) $f->sort_order,
                'created_at_ms' => (int) $f->created_at_ms,
                'updated_at_ms' => (int) $f->updated_at_ms,
                'deleted_at_ms' => $f->deleted_at_ms ? (int) $f->deleted_at_ms : null,
            ]);

        $tags = Tag::where('user_id', $user->id)
            ->where('updated_at_ms', '>', $lastSyncAtMs)
            ->get()
            ->map(fn (Tag $t) => [
                'id' => $t->id,
                'name' => $t->name,
                'created_at_ms' => (int) $t->created_at_ms,
                'updated_at_ms' => (int) $t->updated_at_ms,
                'deleted_at_ms' => $t->deleted_at_ms ? (int) $t->deleted_at_ms : null,
            ]);

        $documents = Document::where('user_id', $user->id)
            ->where('updated_at_ms', '>', $lastSyncAtMs)
            ->with('tags')
            ->get()
            ->map(fn (Document $d) => $this->formatDocument($d));

        $attachments = Attachment::where('user_id', $user->id)
            ->where('updated_at_ms', '>', $lastSyncAtMs)
            ->get()
            ->map(fn (Attachment $a) => [
                'id' => $a->id,
                'document_id' => $a->document_id,
                'inbox_item_id' => $a->inbox_item_id,
                'file_name' => $a->file_name,
                'mime_type' => $a->mime_type,
                'file_size' => (int) $a->file_size,
                'remote_path' => $a->remote_path,
                'is_inline_image' => (bool) $a->is_inline_image,
                'caption' => $a->caption,
                'created_at_ms' => (int) $a->created_at_ms,
                'updated_at_ms' => (int) $a->updated_at_ms,
                'deleted_at_ms' => $a->deleted_at_ms ? (int) $a->deleted_at_ms : null,
            ]);

        $inboxItems = InboxItem::where('user_id', $user->id)
            ->where('updated_at_ms', '>', $lastSyncAtMs)
            ->get()
            ->map(fn (InboxItem $i) => [
                'id' => $i->id,
                'title' => $i->title,
                'content' => $i->content,
                'converted_document_id' => $i->converted_document_id,
                'created_at_ms' => (int) $i->created_at_ms,
                'updated_at_ms' => (int) $i->updated_at_ms,
                'deleted_at_ms' => $i->deleted_at_ms ? (int) $i->deleted_at_ms : null,
            ]);

        return response()->json([
            'server_time_ms' => $serverTimeMs,
            'folders' => $folders,
            'tags' => $tags,
            'documents' => $documents,
            'attachments' => $attachments,
            'inbox_items' => $inboxItems,
            'conflicts' => $conflicts,
        ]);
    }

    private function formatDocument(Document $d): array
    {
        return [
            'id' => $d->id,
            'folder_id' => $d->folder_id,
            'title' => $d->title,
            'content_json' => $d->content_json,
            'plain_text' => $d->plain_text,
            'document_type' => $d->document_type,
            'question_category' => $d->question_category,
            'is_favorite' => (bool) $d->is_favorite,
            'last_opened_at_ms' => $d->last_opened_at_ms ? (int) $d->last_opened_at_ms : null,
            'created_at_ms' => (int) $d->created_at_ms,
            'updated_at_ms' => (int) $d->updated_at_ms,
            'deleted_at_ms' => $d->deleted_at_ms ? (int) $d->deleted_at_ms : null,
            'tag_ids' => $d->tags->pluck('id')->values()->all(),
        ];
    }
}

