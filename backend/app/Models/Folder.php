<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

class Folder extends Model
{
    public $incrementing = false;
    protected $keyType = 'string';

    protected $fillable = [
        'id', 'user_id', 'parent_id', 'name', 'sort_order',
        'created_at_ms', 'updated_at_ms', 'deleted_at_ms',
    ];
}

