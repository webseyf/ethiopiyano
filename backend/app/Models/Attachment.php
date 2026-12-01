<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

class Attachment extends Model
{
    public $incrementing = false;
    protected $keyType = 'string';

    protected $fillable = [
        'id', 'user_id', 'document_id', 'inbox_item_id', 'file_name',
        'mime_type', 'file_size', 'remote_path', 'is_inline_image',
        'caption', 'created_at_ms', 'updated_at_ms', 'deleted_at_ms',
    ];

    protected $casts = [
        'is_inline_image' => 'boolean',
    ];
}

