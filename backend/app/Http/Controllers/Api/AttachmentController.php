<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Attachment;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Storage;
use Symfony\Component\HttpFoundation\StreamedResponse;

class AttachmentController extends Controller
{
    public function upload(Request $request): JsonResponse
    {
        $request->validate([
            'id' => ['required', 'uuid'],
            'file' => ['required', 'file', 'max:25600'], // 25 MB max
        ]);

        $user = $request->user();
        $file = $request->file('file');
        $attachmentId = $request->input('id');

        $path = $file->store("user_attachments/{$user->id}", 'local');
        $nowMs = (int) round(microtime(true) * 1000);

        $attachment = Attachment::updateOrCreate(
            ['id' => $attachmentId, 'user_id' => $user->id],
            [
                'file_name' => $file->getClientOriginalName(),
                'mime_type' => $file->getClientMimeType() ?: 'application/octet-stream',
                'file_size' => $file->getSize() ?: 0,
                'remote_path' => $path,
                'created_at_ms' => $nowMs,
                'updated_at_ms' => $nowMs,
            ]
        );

        return response()->json([
            'id' => $attachment->id,
            'document_id' => $attachment->document_id,
            'inbox_item_id' => $attachment->inbox_item_id,
            'file_name' => $attachment->file_name,
            'mime_type' => $attachment->mime_type,
            'file_size' => (int) $attachment->file_size,
            'remote_path' => $attachment->remote_path,
            'is_inline_image' => (bool) $attachment->is_inline_image,
            'caption' => $attachment->caption,
            'created_at_ms' => (int) $attachment->created_at_ms,
            'updated_at_ms' => (int) $attachment->updated_at_ms,
            'deleted_at_ms' => $attachment->deleted_at_ms ? (int) $attachment->deleted_at_ms : null,
        ]);
    }

    public function download(Request $request, string $id): StreamedResponse|JsonResponse
    {
        $user = $request->user();
        $attachment = Attachment::where('id', $id)
            ->where('user_id', $user->id)
            ->first();

        if (!$attachment || !$attachment->remote_path || !Storage::disk('local')->exists($attachment->remote_path)) {
            return response()->json(['message' => 'Attachment not found'], 404);
        }

        return Storage::disk('local')->download($attachment->remote_path, $attachment->file_name);
    }
}

