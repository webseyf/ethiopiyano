<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;

class Document extends Model
{
    public $incrementing = false;
    protected $keyType = 'string';

    protected $fillable = [
        'id', 'user_id', 'folder_id', 'title', 'content_json', 'plain_text',
        'document_type', 'question_category', 'is_favorite',
        'last_opened_at_ms', 'created_at_ms', 'updated_at_ms', 'deleted_at_ms',
    ];

    protected $casts = [
        'is_favorite' => 'boolean',
    ];

    public function tags(): BelongsToMany
    {
        return $this->belongsToMany(Tag::class, 'document_tags', 'document_id', 'tag_id');
    }
}

