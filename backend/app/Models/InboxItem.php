<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

class InboxItem extends Model
{
    public $incrementing = false;
    protected $keyType = 'string';

    protected $fillable = [
        'id', 'user_id', 'title', 'content', 'converted_document_id',
        'created_at_ms', 'updated_at_ms', 'deleted_at_ms',
    ];
}

